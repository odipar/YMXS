// Package check checks a tune against the rules of SPEC.md, in two parts.
//
// Tune finds errors (SPEC.md 1.11): a value that does not fit a register, a
// count that a timer cannot count, or a number of a source that the tune does
// not have. A player cannot play such a tune.
//
// Writing finds warnings (SPEC.md 6). These rules are about several rows
// together, such as a row that writes a register while an effect runs on it.
// A tune that breaks one plays, but may sound different from what its writer
// meant.
//
// Each function returns every fault, so that a writer can correct them in one
// go. Errors of a file, such as a missing key, are reported by the packages
// text and csv.
package check

import (
	"errors"
	"fmt"
	"maps"
	"math"
	"slices"
	"strconv"
	"strings"

	"github.com/odipar/ymxs/go/ymxs"
)

// Multi returns the errors of the multi. The list is empty where it has none.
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

// Tune returns the errors of the structure, in the order of SPEC.md 1.12: the
// rate, the table, the scales, the transformations, the detunes, the rows, and
// then the rows of the loop with the values kept across the wrap. An error of
// a transformation or of a detune starts with its number and name.
func Tune(tune ymxs.Tune) []string {
	return tuneOf(tune, &work{})
}

// work counts the work of a check, for a test of its cost: the rows read to
// find starts, the starts read, and the source rows read for the mapping, the
// note or the detune of a change.
type work struct {
	rows    int
	starts  int
	sources int
}

// tuneOf is Tune, and also counts its work. To keep the cost low, the starts
// on a timer are read once, and so is each different mapping and each
// different cut, and the levels of each source.
func tuneOf(tune ymxs.Tune, w *work) []string {
	var said []string
	if tune.Rate < 1 {
		said = append(said, fmt.Sprintf("a rate of %d: a player is called at least once"+
			" a second", tune.Rate))
	}
	if rows := len(tune.Table.Rows); rows > ymxs.MostRows {
		said = append(said, TooManyRows(rows))
	}
	said = append(said, table(len(tune.Table.Rows), tune.Table.Repeat, "the tune")...)
	if tune.ToneScale != nil {
		said = append(said, tone(*tune.ToneScale)...)
	}
	if tune.BuzzerScale != nil {
		said = append(said, buzzer(*tune.BuzzerScale)...)
	}
	for at, transformation := range tune.Transformations {
		for _, one := range Transformation(transformation) {
			said = append(said, fmt.Sprintf("transformation %d, %s: %s", at+1,
				ymxs.Reported(transformation.Name), one))
		}
	}
	for at, detune := range tune.Detunes {
		for _, one := range Detune(detune) {
			said = append(said, fmt.Sprintf("detune %d, %s: %s", at+1,
				ymxs.Reported(detune.Name), one))
		}
	}
	// a change is checked against every start on its timer, earlier and
	// later; the values a timer keeps follow from the rows in order (SPEC.md
	// 1.11)
	kept := ymxs.KeptAfter(tune.Table.Rows)
	waits := waitsBefore(&[4]waiting{}, nil, tune.Table.Rows, kept)
	starts := &changes{tune: tune, kept: kept, pitches: &pitches{tune: tune}}
	// the host has each explicit timer before row 0, and then the claims and
	// restores of the rows move it (SPEC.md 1.11)
	explicit := ymxs.Explicit(tune)
	var claimed [4]bool
	before := make([][4]bool, len(tune.Table.Rows))
	for at, row := range tune.Table.Rows {
		before[at] = claimed
		lines := rowOf(starts, at, row, kept[at], waits[at], w)
		lines = append(lines, ownership(row, explicit, &claimed)...)
		for _, one := range lines {
			said = append(said, fmt.Sprintf("row %d: %s", at, one))
		}
	}
	if repeat, repeats := tune.Table.Repeat(); repeats && repeat >= 0 &&
		repeat < len(tune.Table.Rows) {
		if len(said) == 0 {
			said = loop(tune, repeat, kept, waits, starts.pitches, w)
		}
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

// loop returns the errors of the rows from the repeat row on that appear only
// in the loop, for a tune without an error in its first pass (SPEC.md 1.11,
// 1.12). An operation that leaves a field out has the value there that its
// timer keeps across the wrap. Every later pass has the same kept values. A
// deferred start can have other values in the second pass than in the first,
// and a change can then find them in the third. So the loop is checked again
// up to a pass with an error, or one that ends with the effects and the waiting
// values that it began with.
//
// first is the values after each row in the first pass, and before those of
// waiting before each row. pitched has the effects on a pitch target after the
// last row. Where the loop has the same values before and after the repeat
// row, and starts without such an effect, it has the values of the first pass
// for every later row, and has no other errors.
func loop(tune ymxs.Tune, repeat int, first []map[ymxs.Timer]ymxs.Kept,
	before []*[4]waiting, pitched *pitches, w *work) []string {
	rows := tune.Table.Rows
	last := first[len(rows)-1]
	kept := slices.Concat(first[:repeat], ymxs.KeptFrom(last, rows[repeat:]))
	again := func(from *[4]waiting) []*[4]waiting {
		return slices.Concat(before[:repeat],
			waitsBefore(from, last, rows[repeat:], kept[repeat:]))
	}
	waits := again(before[len(rows)])
	if maps.EqualFunc(kept[repeat], first[repeat], alike) &&
		allWaitAlike(waits[repeat], before[repeat]) &&
		allWaitAlike(waits[repeat+1], before[repeat+1]) && pitched.empty() {
		return nil
	}
	starts := &changes{tune: tune, kept: kept, pitches: pitched}
	for {
		began := pitched.copied()
		said := pass(starts, repeat, first, before, waits, w)
		if len(said) != 0 || pitched.same(began) &&
			allWaitAlike(waits[len(rows)], waits[repeat]) {
			return said
		}
		waits = again(waits[len(rows)])
	}
}

// pass returns the errors of one pass of the loop. An operation is checked
// where its timer has other values than in the first pass. A change of a part,
// the note or the detune is always checked, because a start on its timer can
// have other values.
func pass(starts *changes, repeat int, first []map[ymxs.Timer]ymxs.Kept,
	before, waits []*[4]waiting, w *work) []string {
	var said []string
	rows, kept, pitched := starts.tune.Table.Rows, starts.kept, starts.pitches
	for at := repeat; at < len(rows); at++ {
		for _, one := range ymxs.Operations(rows[at]) {
			after, beside := kept[at][one.Timer], waits[at][one.Timer]
			pitched.follow(at, one.Timer, one.Operation, after)
			change, _ := one.Operation.(ymxs.Change)
			if len(change.Mapping) == 0 && !setsPitch(change) &&
				alike(after, first[at][one.Timer]) &&
				waitAlike(beside, before[at][one.Timer]) {
				continue
			}
			for _, line := range operationIn(starts, one.Timer, one.Operation, after,
				beside, w) {
				said = append(said, fmt.Sprintf("row %d, after the wrap: Timer %s: %s", at,
					one.Timer, line))
			}
		}
		pitched.restore(rows[at])
	}
	return said
}

// alike reports whether two timers keep the same values. A part that is
// missing is the identity.
func alike(one, other ymxs.Kept) bool {
	for _, register := range ymxs.Registers {
		if one.Part(register) != other.Part(register) {
			return false
		}
	}
	return one.Target == other.Target && equal(one.Prescaler, other.Prescaler) &&
		equal(one.Count, other.Count) && equal(one.Note, other.Note) &&
		equal(one.Detune, other.Detune) &&
		ymxs.PartOf(one.LevelPart) == ymxs.PartOf(other.LevelPart) &&
		ymxs.PartOf(one.ShapePart) == ymxs.PartOf(other.ShapePart)
}

// equal reports whether two fields have the same value, or are both unset.
func equal[T comparable](one, other *T) bool {
	if one == nil || other == nil {
		return one == other
	}
	return *one == *other
}

// waiting follows one timer after a deferred start. It has the fastest
// prescaler and count that the effect can have beside the kept ones, or nil
// (SPEC.md 1.11). A deferred start replaces the kept values at its row, and
// the effect before it goes on with the earlier values up to the switch. Then
// the effect has the values of the start. The row of the switch is an
// estimate, so both count up to the next start that is not deferred, stop or
// restore.
type waiting struct {
	prescaler *ymxs.Prescaler
	count     *int
	runs      bool      // whether the timer has a start since its last stop or restore
	saved     ymxs.Kept // the values of the last deferred start
}

// after returns these values after an operation. before and after are the kept
// values before and after it.
func (w waiting) after(operation ymxs.Operation, before, after ymxs.Kept) waiting {
	switch o := operation.(type) {
	case ymxs.Start:
		if !o.Deferred || !w.runs {
			return waiting{runs: true}
		}
		return waiting{runs: true, saved: after,
			prescaler: fasterPrescaler(w.prescaler, before.Prescaler),
			count:     fasterCount(w.count, before.Count)}
	case ymxs.Change:
		if o.Prescaler != nil {
			w.prescaler = w.saved.Prescaler
		}
		if o.Count != nil {
			w.count = fasterCount(nil, w.saved.Count)
		}
		return w
	}
	return waiting{}
}

// fasterPrescaler returns the prescaler with the lower divisor, or the one
// that is set.
func fasterPrescaler(one, other *ymxs.Prescaler) *ymxs.Prescaler {
	if one == nil || other != nil && ymxs.Divides(*other) < ymxs.Divides(*one) {
		return other
	}
	return one
}

// fasterCount returns the lower count, or the one that is set. A count outside
// a byte has an error on the row that sets it, and is left out here.
func fasterCount(one, other *int) *int {
	if other == nil || len(count(*other)) != 0 ||
		one != nil && ymxs.Ticks(*one) <= ymxs.Ticks(*other) {
		return one
	}
	return other
}

// waitsBefore returns the waiting of each timer before each of these rows, and
// after the last one. from and before are those before the first row, and kept
// is the values after each row. A tune without a deferred start has one empty
// value for all rows.
func waitsBefore(from *[4]waiting, before map[ymxs.Timer]ymxs.Kept, rows []ymxs.Row,
	kept []map[ymxs.Timer]ymxs.Kept) []*[4]waiting {
	defers := slices.ContainsFunc(rows, func(row ymxs.Row) bool {
		for _, one := range row.Operations {
			if start, ok := one.(ymxs.Start); ok && start.Deferred {
				return true
			}
		}
		return false
	})
	if !defers && allWaitAlike(from, &[4]waiting{}) {
		return slices.Repeat([]*[4]waiting{from}, len(rows)+1)
	}
	out := []*[4]waiting{from}
	for at, row := range rows {
		if len(row.Operations) != 0 || len(row.Restores) != 0 {
			now := *from
			for timer, one := range row.Operations {
				now[timer] = now[timer].after(one, before[timer], kept[at][timer])
			}
			for timer, restores := range row.Restores {
				if restores {
					now[timer] = waiting{}
				}
			}
			from = &now
		}
		out = append(out, from)
		before = kept[at]
	}
	return out
}

// waitAlike reports whether two timers have the same values of waiting.
func waitAlike(one, other waiting) bool {
	return one.runs == other.runs && equal(one.prescaler, other.prescaler) &&
		equal(one.count, other.count) && alike(one.saved, other.saved)
}

// allWaitAlike is waitAlike for all timers.
func allWaitAlike(one, other *[4]waiting) bool {
	return one == other || slices.EqualFunc(one[:], other[:], waitAlike)
}

// ownership returns the errors of one row about explicit timers (SPEC.md
// 1.12, per row, step 4). claimed is the explicit timers that the tune has before
// the row, and is updated to those after it. A timer belongs to the tune in
// the frame of the row that claims it, and to the host after the frame that
// restores it (4.7).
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

// Transformation returns the errors of a transformation: its number of
// entries, and then each entry that is outside a byte.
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

// Detune returns the errors of a detune: its number of entries. An entry can
// be any number, and the check adds it to each note that a timer has with it
// (SPEC.md 3.10.7).
func Detune(detune ymxs.Detune) []string {
	if sized(detune) {
		return nil
	}
	return []string{fmt.Sprintf("the detune has %d entries, and a detune has 1 to %d",
		len(detune.Entries), ymxs.MostLevels)}
}

// sized reports whether the number of entries is allowed (SPEC.md 3.10.3).
func sized(detune ymxs.Detune) bool {
	return len(detune.Entries) >= 1 && len(detune.Entries) <= ymxs.MostLevels
}

// tone returns the errors of the tone scale. The highest period has entry 0
// at 4,095, the most of two registers, so each entry fits them (SPEC.md
// 3.10.2).
func tone(scale ymxs.Scale) []string {
	var said []string
	if scale.Period < 1 || scale.Period > mostTone {
		said = append(said, fmt.Sprintf("tone scale: a period of %d for entry 0: a tone"+
			" scale has 1 to %d, which is 65536 times the period", scale.Period, mostTone))
	}
	for _, one := range octave(scale) {
		said = append(said, "tone scale: "+one)
	}
	return said
}

// buzzer returns the errors of the buzzer scale. Each period above 0 is right,
// since the envelope period has 16 bits (SPEC.md 3.10.2).
func buzzer(scale ymxs.Scale) []string {
	var said []string
	if scale.Period < 1 || scale.Period > math.MaxInt32 {
		said = append(said, fmt.Sprintf("buzzer scale: a period of %d for entry 0: a buzzer"+
			" scale has 1 to %d, which is 65536 times the period", scale.Period,
			math.MaxInt32))
	}
	for _, one := range octave(scale) {
		said = append(said, "buzzer scale: "+one)
	}
	return said
}

// octave returns the error of the number of entries in an octave.
func octave(scale ymxs.Scale) []string {
	if slices.Contains(octaves, scale.Octave) {
		return nil
	}
	return []string{fmt.Sprintf("an octave of %d entries: it has 128, 256, 512, 1024, 2048,"+
		" 4096, 8192 or 16384", scale.Octave)}
}

// mostTone is the highest period of a tone scale (SPEC.md 3.10.2).
const mostTone = 268402687

// octaves is the numbers of entries that an octave can have (SPEC.md 3.10.2).
var octaves = []int{128, 256, 512, 1024, 2048, 4096, 8192, 16384}

// rowOf returns the errors of the row with number at: its registers, the
// operation on each timer, and the sync lengths. starts is the starts of the
// tune on each timer, kept the values that each timer keeps after the row, and
// waits those beside them. A voice keeps its sync length, so a wrong length is
// reported once, for the row that sets it.
func rowOf(starts *changes, at int, row ymxs.Row, kept map[ymxs.Timer]ymxs.Kept,
	waits *[4]waiting, w *work) []string {
	var said []string
	for _, one := range ymxs.Registered(row) {
		most := ymxs.Most(one.Register)
		if one.Value < 0 || one.Value > most {
			said = append(said, fmt.Sprintf("%s is 0 to %d, and this row sets it to %d",
				one.Register, most, one.Value))
		}
	}
	for _, one := range ymxs.Operations(row) {
		starts.pitches.follow(at, one.Timer, one.Operation, kept[one.Timer])
		for _, line := range operationIn(starts, one.Timer, one.Operation, kept[one.Timer],
			waits[one.Timer], w) {
			said = append(said, fmt.Sprintf("Timer %s: %s", one.Timer, line))
		}
	}
	starts.pitches.restore(row)
	for _, voice := range ymxs.Voices {
		if steps, set := row.SyncSteps[voice]; set && (steps < 1 || steps > ymxs.MostSteps) {
			said = append(said, fmt.Sprintf("a sync length of %d for voice %s: a sync is 1"+
				" to %d steps", steps, voice, ymxs.MostSteps))
		}
	}
	return said
}

// operationIn returns the errors of the operation on one timer, in the order
// of SPEC.md 1.12, per timer. kept is the values that the timer keeps after
// the row. A start is checked with these, since it may have left some of them
// out. The rate of a change is checked with beside too, the parts of registers
// and its cut against every start on the timer, in starts, and its note, its
// detune, its level part and its shape part against the effects that the timer
// can run.
func operationIn(starts *changes, timer ymxs.Timer, effect ymxs.Operation, kept ymxs.Kept,
	beside waiting, w *work) []string {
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
		pitch := ymxs.IsPitch(kept.Target)
		if pitch {
			said = append(said, missing(tune, e, kept)...)
		}
		said = append(said, supplied(e.Change, tune)...)
		said = append(said, rated(e.Change, kept, waiting{})...)
		if selects && kept.Target != nil && !(pitch && e.Source == ymxs.Frame) {
			said = append(said, runs(tune, e, kept.Target, kept)...)
		}
		return append(said, numbered(e.Change, tune)...)
	case ymxs.Change:
		var said []string
		if e.Prescaler == nil && e.Count == nil && len(e.Mapping) == 0 && e.Cut == nil &&
			!setsPitch(e) && !e.TimerReset && !e.PlaceReset {
			said = append(said, "a change of no field and no reset: a change sets one at"+
				" least")
		}
		said = append(said, supplied(e, tune)...)
		// the rate was reported already for the row that set it, where this
		// change has only a mapping or a cut
		if e.Prescaler != nil || e.Count != nil {
			said = append(said, rated(e, kept, beside)...)
		}
		said = append(said, numbered(e, tune)...)
		if len(e.Mapping) != 0 {
			said = append(said, starts.on(timer, w).ofMapping(e.Mapping, w)...)
		}
		if setsPitch(e) {
			said = append(said, starts.pitches.of(timer, e, w)...)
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

// setsPitch reports whether the change sets the note, the detune, the level
// part or the shape part.
func setsPitch(change ymxs.Change) bool {
	return change.Note != nil || change.Detune != nil || change.LevelPart != nil ||
		change.ShapePart != nil
}

// missing returns the errors of a start on a pitch target: a note, a detune or
// a scale that is missing, and copy from frame (SPEC.md 1.11, 3.10).
func missing(tune ymxs.Tune, start ymxs.Start, kept ymxs.Kept) []string {
	var said []string
	if kept.Note == nil {
		said = append(said, "a start of no note, and this timer keeps none")
	}
	if kept.Detune == nil {
		said = append(said, "a start of no detune, and this timer keeps none")
	}
	named := ymxs.TargetName(kept.Target)
	if ymxs.ScaleOf(tune, kept.Target) == nil {
		if _, ok := kept.Target.(ymxs.PitchBuzzer); ok {
			said = append(said, "a start on "+named+", and the tune has no buzzer scale")
		} else {
			said = append(said, "a start on "+named+", and the tune has no tone scale")
		}
	}
	if start.Source == ymxs.Frame {
		said = append(said, "copy from frame on "+named+", which reads levels and not the"+
			" values of a frame")
	}
	return said
}

// supplied returns the errors of the count, the note and the detune that a
// change sets (SPEC.md 1.11).
func supplied(change ymxs.Change, tune ymxs.Tune) []string {
	var said []string
	if change.Count != nil {
		said = append(said, count(*change.Count)...)
	}
	if change.Note != nil && !entry(*change.Note) {
		said = append(said, fmt.Sprintf("a note of %d: a note is an entry of a scale, 0 to"+
			" %d", *change.Note, ymxs.LastNote))
	}
	most := len(tune.Detunes)
	if change.Detune != nil && (*change.Detune < 1 || *change.Detune > most) {
		said = append(said, fmt.Sprintf("a detune of %d, and the tune has %d",
			*change.Detune, most))
	}
	return said
}

// entry reports whether a scale has this entry (SPEC.md 3.10.2).
func entry(number int) bool {
	return number >= 0 && number <= ymxs.LastNote
}

// rated returns the error of the rate of a change: the ticks a second of the
// prescaler and count that the timer keeps after it (SPEC.md 1.11). For a
// field that the change leaves out the value in beside counts too, and the
// highest rate is reported.
func rated(change ymxs.Change, kept ymxs.Kept, beside waiting) []string {
	prescaler, counted := kept.Prescaler, kept.Count
	if change.Prescaler == nil {
		prescaler = fasterPrescaler(prescaler, beside.prescaler)
	}
	if change.Count == nil {
		counted = fasterCount(counted, beside.count)
	}
	if prescaler != nil && counted != nil {
		return rate(*prescaler, *counted)
	}
	return nil
}

// numbered returns an error for each number in the mapping of a change that
// no transformation of the tune has: the parts of the registers in order, the
// level part and the shape part (SPEC.md 1.11, 1.12).
func numbered(change ymxs.Change, tune ymxs.Tune) []string {
	var said []string
	most := len(tune.Transformations)
	var parts []int
	for _, one := range ymxs.Ordered(change.Mapping) {
		parts = append(parts, one.Value)
	}
	for _, part := range []*int{change.LevelPart, change.ShapePart} {
		if part != nil {
			parts = append(parts, *part)
		}
	}
	for _, part := range parts {
		if part < 0 || part > most {
			said = append(said, fmt.Sprintf("a mapping through transformation %d, and the"+
				" tune has %d", part, most))
		}
	}
	return said
}

// cutOf returns the errors of the cut of a start, for a source of that many
// rows. A source without rows has another error, so its cut is not checked
// (SPEC.md 1.12). Copy from frame has one row (SPEC.md 3.8.4).
func cutOf(cut ymxs.Cut, rows int) []string {
	if rows == 0 {
		return nil
	}
	return append(within(cut, rows), ordered(cut)...)
}

// within returns an error for the first and for the last row of a cut, where
// it is outside the rows of the source (SPEC.md 3.7.1).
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

// ordered returns the error of a cut that ends before it begins (SPEC.md
// 3.7.1).
func ordered(cut ymxs.Cut) []string {
	if cut.Last < cut.First {
		return []string{fmt.Sprintf("a cut of rows %d to %d: a cut ends at or after the row"+
			" it begins at", cut.First, cut.Last)}
	}
	return nil
}

// begins returns the error of a change whose cut begins below row 0. It does
// not depend on a source, so it is also found on a timer without a start
// (SPEC.md 1.12).
func begins(cut ymxs.Cut) []string {
	if cut.First < 0 {
		return []string{fmt.Sprintf("a cut of rows %d to %d: a cut begins at row 0 or after"+
			" it", cut.First, cut.Last)}
	}
	return nil
}

// mostValues is the most values in a row of a source (SPEC.md 1.8).
const mostValues = 3

// Source returns the errors of a source that do not depend on a target: its
// table, the number of values in its rows, and values below 0. The upper
// limit of a value depends on the register and the transformation, and is
// checked for each start.
func Source(source ymxs.Source) []string {
	said := table(len(source.Table.Rows), source.Table.Repeat, "the source")
	said = append(said, widths(source)...)
	return append(said, below(source)...)
}

// widths returns the errors in the number of values: the first row without 1
// to 3 values, and the first row with another number than row 0 (SPEC.md
// 1.11).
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

// below returns an error for each value below 0, in row order.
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

// widthsOn returns the errors in the number of values, for a source that a
// start plays on the target. Row 0 must have a value for each register of the
// target (SPEC.md 1.11).
func widthsOn(source ymxs.Source, target ymxs.Target) []string {
	said := widths(source)
	rows := source.Table.Rows
	if len(rows) > 0 && len(rows[0]) != ymxs.TargetColumns(target) {
		said = append(said, fmt.Sprintf("a source of %d values a row on %s, which reads %d",
			len(rows[0]), ymxs.TargetName(target), ymxs.TargetColumns(target)))
	}
	return said
}

// read is a row of values to check, with its number. A value is -1 where a
// row of the tune does not set that register. No check reports a -1 here.
type read struct {
	at     int
	values []int
}

// reads returns the rows to check for a start of a source on the target. For
// copy from frame these are the rows of the tune that set a register of the
// target. A value that does not fit its register is -1 there, since it is an
// error of that row already (SPEC.md 3.8.4).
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

// through returns the transformation with this number, and true. It returns
// false for the identity, and also for a number that the tune does not have,
// which is reported as an error of the mapping.
func through(tune ymxs.Tune, part int) (ymxs.Transformation, bool) {
	if part >= 1 && part <= len(tune.Transformations) {
		return tune.Transformations[part-1], true
	}
	return ymxs.Transformation{}, false
}

// key returns the error of a source value that is too large for its
// transformation: value i of row at. With copies the value is that of a
// register in row at of the tune (SPEC.md 3.8.4).
func key(target ymxs.Target, copies bool, at, i, value, last int) string {
	if copies {
		return fmt.Sprintf("row %d sets %s to %d, which copy from frame on %s reads, and a"+
			" key is 0 to %d", at, ymxs.TargetRegisters(target)[i], value,
			ymxs.TargetName(target), last)
	}
	return fmt.Sprintf("a source on %s whose row %d is %d, and a key is 0 to %d",
		ymxs.TargetName(target), at, value, last)
}

// runs returns the errors of the source of a start, in the order of SPEC.md
// 1.12, source checks.
//
//   - Its table, the number of values in its rows, and values below 0.
//   - Values too large for their register, or for their transformation. This is
//     skipped where the rows do not have the number of values that the target
//     writes.
//   - Results of a transformation that are too large for the register. For a
//     pitch target pitchedOf has these checks.
//   - The cut.
//
// target is the target that the timer keeps after the row, and kept has the
// parts, the note and the detune.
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
	if fits && ymxs.IsPitch(target) {
		said = append(said, pitchedOf(tune, pitchOf(start.Source, target, kept))...)
	} else if fits {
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

// pitchedOf returns the errors of the values of the source of effect, a start
// on a pitch target: the levels and the shapes above 15 or above the last key
// of their part, the levels without an entry in the detune, the mapped shapes
// above 15, and the entries outside the scale (SPEC.md 1.12, source checks).
func pitchedOf(tune ymxs.Tune, effect pitch) []string {
	var said []string
	mosts := ymxs.TargetMosts(effect.target)
	rows := reads(tune, effect.source, effect.target)
	for _, row := range rows {
		for i, value := range row.values {
			if value > mosts[i] {
				format := "a source on %s whose row %d is %d, and the target is 0 to %d"
				if i == levelAt {
					format = "a source on %s whose row %d is %d, and a level is 0 to %d"
				}
				said = append(said, fmt.Sprintf(format, ymxs.TargetName(effect.target), row.at,
					value, mosts[i]))
			} else if transformation, ok := through(tune, effect.part(i)); ok {
				if last, sized := ymxs.LastKey(transformation); sized && value > last {
					said = append(said, key(effect.target, false, row.at, i, value, last))
				}
			}
		}
	}
	for i := range mosts {
		said = append(said, beyond(tune, effect, i, different(rows, i), false)...)
	}
	return append(said, outside(tune, effect, different(rows, levelAt))...)
}

// The index of the level in a row of a pitch source, and that of the shape
// (SPEC.md 3.10.1).
const (
	levelAt = 0
	shapeAt = 1
)

// different returns the different levels in the rows of a pitch source, or the
// different shapes, in the order of the first row with each. A value outside 0
// to 15 has an error, and is left out.
func different(rows []read, i int) []int {
	var out []int
	for _, row := range rows {
		value := row.values[i]
		if value >= 0 && value < ymxs.MostLevels && !slices.Contains(out, value) {
			out = append(out, value)
		}
	}
	return out
}

// detuned returns the detune with this number, and true. It returns false
// where the timer has none, for a number that the tune does not have, and for
// a detune with a wrong number of entries: each was reported before.
func detuned(tune ymxs.Tune, number int) (ymxs.Detune, bool) {
	if number < 1 || number > len(tune.Detunes) {
		return ymxs.Detune{}, false
	}
	return tune.Detunes[number-1], sized(tune.Detunes[number-1])
}

// mapsTo returns the level or the shape that value maps to through part, and
// true. It returns false where another line has the error: for a part that the
// tune does not have, and for a transformation with a wrong number of entries,
// without this key, or with an entry outside a byte.
func mapsTo(tune ymxs.Tune, part, value int) (int, bool) {
	if part == ymxs.Identity {
		return value, true
	}
	transformation, ok := through(tune, part)
	if last, sized := ymxs.LastKey(transformation); !ok || !sized || value > last {
		return 0, false
	}
	written := transformation.Entries[value]
	return written, written >= 0 && written <= ymxs.MostEntry
}

// beyond returns an error for each row of the source of effect with a level
// that the detune does not have after the level part, or with a shape above 15
// after the shape part, in row order. i is levelAt or shapeAt, and values is
// the different ones of the source. With keys there is also an error for each
// one above the last key of the part.
func beyond(tune ymxs.Tune, effect pitch, i int, values []int, keys bool) []string {
	if !slices.ContainsFunc(values, func(value int) bool {
		return beyondOf(tune, effect, i, 0, value, keys) != ""
	}) {
		return nil
	}
	var said []string
	for _, row := range reads(tune, effect.source, effect.target) {
		if value := row.values[i]; value >= 0 && value < ymxs.MostLevels {
			if wrong := beyondOf(tune, effect, i, row.at, value, keys); wrong != "" {
				said = append(said, wrong)
			}
		}
	}
	return said
}

// beyondOf returns the error of one level or shape, that of row at. It is empty
// where there is none.
func beyondOf(tune ymxs.Tune, effect pitch, i, at, value int, keys bool) string {
	part := effect.part(i)
	if transformation, ok := through(tune, part); ok && keys {
		if last, sized := ymxs.LastKey(transformation); sized && value > last {
			return key(effect.target, false, at, i, value, last)
		}
	}
	most, limit := ymxs.Most(ymxs.R13), "the target is 0 to"
	if i == levelAt {
		detune, ok := detuned(tune, effect.detune)
		if !ok {
			return ""
		}
		most, limit = len(detune.Entries)-1, "the detune has levels 0 to"
	}
	mapped, ok := mapsTo(tune, part, value)
	if !ok || mapped <= most {
		return ""
	}
	name := ymxs.TargetName(effect.target)
	if part == ymxs.Identity {
		return fmt.Sprintf("a source on %s whose row %d is %d, and %s %d", name, at, value,
			limit, most)
	}
	return fmt.Sprintf("value %d of row %d maps to %d on %s, and %s %d", i, at, mapped, name,
		limit, most)
}

// outside returns an error for each level of the source whose entry is outside
// the scale, with the level part, the detune and the note of effect (SPEC.md
// 3.10.3, 3.10.4). A level that the detune does not have is skipped, and so is
// each level where the note is wrong.
func outside(tune ymxs.Tune, effect pitch, levels []int) []string {
	detune, ok := detuned(tune, effect.detune)
	if !ok || !entry(effect.note) {
		return nil
	}
	var said []string
	for _, level := range levels {
		mapped, ok := mapsTo(tune, effect.levelPart, level)
		if !ok || mapped >= len(detune.Entries) {
			continue
		}
		if at := effect.note + detune.Entries[mapped]; !entry(at) {
			said = append(said, fmt.Sprintf("level %d of the source is entry %d of the"+
				" scale, and a scale has entries 0 to %d", level, at, ymxs.LastNote))
		}
	}
	return said
}

// mapped returns the errors of mapped values that are too large for their
// register, in the order of the source rows. parts has the number of a
// transformation for each register. A value is skipped where its
// transformation has an error or does not exist, since that was reported
// before (SPEC.md 1.12).
//
// For a change this also reports values that are too large through the
// identity, or for their transformation. For a start both were checked
// before.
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

// pitch is an effect on a pitch target: the source and the target of its
// start, and the note, the detune, the level part and the shape part that it
// has. A note or a detune that is missing is unset. A tone has no shape, and
// its shape part is always the identity.
type pitch struct {
	source    int
	target    ymxs.Target
	note      int
	detune    int
	levelPart int
	shapePart int
}

// pitchOf returns the effect of a start of the source with this number on a
// pitch target. kept is the values that its timer keeps after the row.
func pitchOf(source int, target ymxs.Target, kept ymxs.Kept) pitch {
	p := pitch{source: source, target: target, note: unset, detune: unset}
	return p.after(ymxs.Change{Note: kept.Note, Detune: kept.Detune,
		LevelPart: kept.LevelPart, ShapePart: kept.ShapePart})
}

// unset is the note or the detune of a timer that keeps none. It is a number
// that neither can have.
const unset = -1

// numberOr returns the value of a field, or other where it is missing.
func numberOr(field *int, other int) int {
	if field == nil {
		return other
	}
	return *field
}

// after returns this effect after a change. A field that the change leaves out
// stays as it is.
func (p pitch) after(change ymxs.Change) pitch {
	p.note = numberOr(change.Note, p.note)
	p.detune = numberOr(change.Detune, p.detune)
	p.levelPart = numberOr(change.LevelPart, p.levelPart)
	if _, ok := p.target.(ymxs.PitchBuzzer); ok {
		p.shapePart = numberOr(change.ShapePart, p.shapePart)
	}
	return p
}

// part returns the part for a value of a source row, levelAt or shapeAt.
func (p pitch) part(i int) int {
	if i == levelAt {
		return p.levelPart
	}
	return p.shapePart
}

// pitches has the effects on a pitch target that each timer can run, for the
// check of a change of the note, the detune, the level part or the shape part
// (SPEC.md 3.10.7). The check passes each operation on with follow, in the
// order of the rows.
//
// A deferred start begins at a row that the check does not know. The effect
// before it counts on, and the start counts with each change after it. A
// change before the switch leaves it as it is (SPEC.md 3.5.5), so it also
// counts with the values of its row, up to the next deferred start.
type pitches struct {
	tune ymxs.Tune
	// the timers with a start since their last stop or restore, each with its
	// effects on a pitch target
	timers [4]*effects
	// the different levels of each source on each target, and then the
	// different shapes, for the check of a change
	values map[played][][]int
}

// effects has the effects on one timer, each with the row of the first start
// that has it. running is those that can run, in the order of these rows.
// pending is the last deferred start with the values of its row, or none.
type effects struct {
	running []pitchAt
	pending []pitchAt
	found   map[pitch]bool // those in running
}

// pitchAt is an effect, and the row of the first start that has it.
type pitchAt struct {
	pitch pitch
	row   int
}

// played is a source on a target.
type played struct {
	source int
	target ymxs.Target
}

// add puts the effects in running that it does not have.
func (e *effects) add(more []pitchAt) {
	for _, one := range more {
		if !e.found[one.pitch] {
			if e.found == nil {
				e.found = map[pitch]bool{}
			}
			e.found[one.pitch] = true
			e.running = append(e.running, one)
		}
	}
}

// copied returns the effects of each timer as they are now, without their
// rows.
func (p *pitches) copied() [4]*effects {
	out := p.timers
	for timer, on := range out {
		if on != nil {
			out[timer] = &effects{pending: on.pending, found: maps.Clone(on.found)}
		}
	}
	return out
}

// same reports whether each timer has the effects of other.
func (p *pitches) same(other [4]*effects) bool {
	return slices.EqualFunc(p.timers[:], other[:], func(one, other *effects) bool {
		if one == nil || other == nil {
			return one == other
		}
		return maps.Equal(one.found, other.found) && slices.EqualFunc(one.pending,
			other.pending, func(a, b pitchAt) bool { return a.pitch == b.pitch })
	})
}

// empty reports whether no timer can run an effect on a pitch target.
func (p *pitches) empty() bool {
	for _, on := range p.timers {
		if on != nil && len(on.running)+len(on.pending) != 0 {
			return false
		}
	}
	return true
}

// follow follows the operation on the timer in row at. kept is the values that
// the timer keeps after the row.
func (p *pitches) follow(at int, timer ymxs.Timer, operation ymxs.Operation,
	kept ymxs.Kept) {
	on := p.timers[timer]
	switch o := operation.(type) {
	case ymxs.Start:
		var start []pitchAt
		if ymxs.IsPitch(kept.Target) {
			start = []pitchAt{{row: at, pitch: pitchOf(o.Source, kept.Target, kept)}}
		}
		if o.Deferred && on != nil {
			on.add(on.pending)
			on.pending = start
			return
		}
		p.timers[timer] = &effects{}
		p.timers[timer].add(start)
	case ymxs.Change:
		if on == nil || !setsPitch(o) {
			return
		}
		after := &effects{pending: on.pending}
		for _, one := range slices.Concat(on.running, on.pending) {
			after.add([]pitchAt{{row: one.row, pitch: one.pitch.after(o)}})
		}
		p.timers[timer] = after
	case ymxs.Stop:
		p.timers[timer] = nil
	}
}

// restore follows the restores of a row, which end the effects of their timers
// after its operations (SPEC.md 4.7).
func (p *pitches) restore(row ymxs.Row) {
	for timer, restores := range row.Restores {
		if restores {
			p.timers[timer] = nil
		}
	}
}

// of returns the errors of a change on the timer, which was followed already.
// A new detune or level part is checked against the levels of the source, and a
// new shape part against its shapes. With a new note, detune or level part the
// entries are checked too. Each check visits the effects that differ in a value
// that it reads. An error begins with "start of row S: " (SPEC.md 1.12).
func (p *pitches) of(timer ymxs.Timer, change ymxs.Change, w *work) []string {
	on := p.timers[timer]
	if on == nil {
		return nil
	}
	var said []string
	if change.LevelPart != nil || change.Detune != nil {
		said = append(said, on.report(func(one pitch) pitch {
			one.note, one.shapePart = unset, ymxs.Identity
			return one
		}, func(one pitch) []string {
			return beyond(p.tune, one, levelAt, p.valuesOf(one, levelAt, w),
				change.LevelPart != nil)
		})...)
	}
	if change.ShapePart != nil {
		said = append(said, on.report(func(one pitch) pitch {
			one.note, one.detune, one.levelPart = unset, unset, ymxs.Identity
			return one
		}, func(one pitch) []string {
			return beyond(p.tune, one, shapeAt, p.valuesOf(one, shapeAt, w), true)
		})...)
	}
	if change.LevelPart != nil || change.Detune != nil || change.Note != nil {
		said = append(said, on.report(func(one pitch) pitch {
			one.shapePart = ymxs.Identity
			return one
		}, func(one pitch) []string {
			return outside(p.tune, one, p.valuesOf(one, levelAt, w))
		})...)
	}
	return said
}

// report returns the errors of the effects that can run, each with the row of
// its start. of returns an effect with only the values that the check reads,
// and the first effect with the same ones is checked.
func (e *effects) report(of func(one pitch) pitch, check func(one pitch) []string) []string {
	var said []string
	read := map[pitch]bool{}
	for _, effect := range e.running {
		one := of(effect.pitch)
		if read[one] {
			continue
		}
		read[one] = true
		for _, line := range check(one) {
			said = append(said, fmt.Sprintf("start of row %d: ", effect.row)+line)
		}
	}
	return said
}

// valuesOf returns the different levels or shapes to check for an effect. A
// tone has no shapes. The rows of a source are read once for each target.
func (p *pitches) valuesOf(one pitch, i int, w *work) []int {
	source := played{source: one.source, target: one.target}
	found, ok := p.values[source]
	if !ok {
		found = p.read(source, w)
		if p.values == nil {
			p.values = map[played][][]int{}
		}
		p.values[source] = found
	}
	if i >= len(found) {
		return nil
	}
	return found[i]
}

// read returns the different levels in a source, and then the different
// shapes. There are none where its start has an error in its source number, or
// in the number of values of its source.
func (p *pitches) read(one played, w *work) [][]int {
	if one.source == ymxs.Frame || !ymxs.Selects(p.tune, one.source) {
		return nil
	}
	source, _ := ymxs.SourceAt(p.tune, one.source)
	if len(widthsOn(source, one.target)) != 0 {
		return nil
	}
	rows := reads(p.tune, one.source, one.target)
	w.sources += len(rows)
	var out [][]int
	for i := range ymxs.TargetColumns(one.target) {
		out = append(out, different(rows, i))
	}
	return out
}

// changes has the starts on each timer, for the check of a change. They are
// read only for a timer that has a change with a mapping or a cut, at the
// first one. pitches is for a change of the note, the detune, the level part or
// the shape part. kept is the values that each timer keeps after each row.
type changes struct {
	tune    ymxs.Tune
	kept    []map[ymxs.Timer]ymxs.Kept
	pitches *pitches
	timers  map[ymxs.Timer]*started
}

// on returns the starts on the timer. The first call reads all rows.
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

// begun is a start, for the check of a change: its row and source, and the
// target and mapping that its timer keeps after the row. fits is whether the
// source has a value for each register of the target.
type begun struct {
	row    int
	source int
	target ymxs.Target
	kept   ymxs.Kept
	fits   bool
}

// started has the starts on one timer, in row order. A start with an error in
// its source number or target is left out. mappings and cuts have the errors
// of each mapping and cut that was checked before, so that an equal one is
// not checked again.
type started struct {
	tune     ymxs.Tune
	begun    []begun
	mappings map[string][]string
	cuts     map[ymxs.Cut][]string
}

// add adds the start at row at. It is left out where the tune does not have
// its source, where the timer has no target, and for copy from frame on a
// pitch target: the start itself has the error (SPEC.md 1.12).
func (s *started) add(at int, start ymxs.Start, kept ymxs.Kept) {
	if !ymxs.Selects(s.tune, start.Source) || kept.Target == nil ||
		start.Source == ymxs.Frame && ymxs.IsPitch(kept.Target) {
		return
	}
	source, ok := ymxs.SourceAt(s.tune, start.Source)
	s.begun = append(s.begun, begun{row: at, source: start.Source, target: kept.Target,
		kept: kept, fits: !ok || len(widthsOn(source, kept.Target)) == 0})
}

// ofCut returns the errors of a change to the cut: a first row below 0, an
// end before the beginning, and then, for each source that a start on this
// timer plays, a row outside it. The last kind begins with "start of row S: "
// (SPEC.md 1.12). A source without rows is skipped.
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

// ofMapping returns the errors of a change to the mapping on this timer.
func (s *started) ofMapping(mapping map[ymxs.Register]int, w *work) []string {
	key := keyOf(mapping)
	if said, ok := s.mappings[key]; ok {
		return said
	}
	said := s.read(mapping, w)
	s.mappings[key] = said
	return said
}

// read checks a mapping against every start on the timer, before and after
// the change. The registers that the mapping leaves out keep the part they
// have at that start. An error begins with "start of row S: " (SPEC.md 1.12).
//
// Starts with the same source, target and parts are checked once, for the
// first of them. A start is skipped where its source does not have the number
// of values that its target writes, and on a pitch target, which uses no
// mapping (SPEC.md 3.10.4).
func (s *started) read(mapping map[ymxs.Register]int, w *work) []string {
	var said []string
	seen := map[string]bool{}
	for _, one := range s.begun {
		if !one.fits || ymxs.IsPitch(one.target) {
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

// keyOf returns a text of the mapping, for use as the key of a map. Equal
// mappings have equal texts.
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

// rate returns the errors of a rate. A 68000 must be able to serve its ticks.
// Where the count itself is wrong only that is reported.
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

// TooManyRows returns the message for a tune with too many rows (SPEC.md
// 1.11). A reader checks this before it builds the rows (json.md 8.1, csv.md
// 5.1).
func TooManyRows(rows int) string {
	return fmt.Sprintf("the tune has %d rows, and a tune has 1 to %d", rows, ymxs.MostRows)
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

// MustMulti returns the multi where it has no errors, and otherwise an error
// with all of them.
func MustMulti(multi ymxs.Multi) (ymxs.Multi, error) {
	if said := Multi(multi); len(said) > 0 {
		return multi, errors.New(strings.Join(said, "\n"))
	}
	return multi, nil
}

// MustTune returns the tune where it has no errors, and otherwise an error
// with all of them.
func MustTune(tune ymxs.Tune) (ymxs.Tune, error) {
	if said := Tune(tune); len(said) > 0 {
		return tune, errors.New(strings.Join(said, "\n"))
	}
	return tune, nil
}

// ------------------------------------------------------- SPEC.md 6

// effect is an effect that a start puts on a timer. The target, mapping, rate
// and cut are those at the row of the start, also for a deferred start that
// begins later (SPEC.md 1.7).
type effect struct {
	start ymxs.Start
	kept  ymxs.Kept
	cut   ymxs.Cut
}

func (e effect) target() ymxs.Target {
	return e.kept.Target
}

// copies reports whether the source of the effect is copy from frame.
func (e effect) copies() bool {
	return e.start.Source == ymxs.Frame
}

// writesAs reports whether both effects write the same registers, and both or
// neither of them by copy from frame.
func (e effect) writesAs(other effect) bool {
	return e.target() == other.target() && e.copies() == other.copies()
}

// running is the effect that runs on one timer, its first row, the row on
// which it ends, and the rows that wrote one of its registers in that time.
// begun is set for a deferred start, whose first row is an estimate. changed
// is set where only a stop or another start ends the run for Unheard, and
// wrapped where the tune has a warning of rule 1(d) for the effect.
type running struct {
	effect     effect
	from       int
	until      int
	begun      bool
	changed    bool
	wrapped    bool
	first      int
	last       int
	collisions int
}

func (r *running) target() ymxs.Target {
	return r.effect.target()
}

// reckoned reports whether the first or the last row of this run is an
// estimate (SPEC.md 6.3).
func (r *running) reckoned() bool {
	return r.until != math.MaxInt32 || r.begun
}

// Writing returns the warnings of SPEC.md 6. A tune that breaks one of these
// rules plays, but may sound different from what its writer meant.
//
// A tune has no row for the end of a source that plays once, so that end is
// estimated from its rate (ymxs.Frames). A warning that depends on it has
// that in its text.
func Writing(tune ymxs.Tune) []string {
	return newWriting(tune).run()
}

func newWriting(tune ymxs.Tune) *writing {
	return &writing{tune: tune,
		running: map[ymxs.Timer]*running{},
		pending: map[ymxs.Timer]effect{},
		kept:    map[ymxs.Timer]ymxs.Kept{},
		again:   ymxs.None, dropped: map[ymxs.Timer][]effect{}}
}

// writing goes through the rows, and follows what runs on each timer and the
// values that it keeps.
type writing struct {
	tune    ymxs.Tune
	said    []string
	running map[ymxs.Timer]*running
	pending map[ymxs.Timer]effect
	kept    map[ymxs.Timer]ymxs.Kept
	set     map[ymxs.Register]bool // the registers set so far, for rule 4
	// The values of R7 to R10 for rule 5. One without an entry is unknown,
	// and counts as heard.
	silences map[ymxs.Register]silence
	// For each timer the registers of the effects that a deferred start has
	// replaced, up to the next start that is not deferred, stop or restore.
	// The switch is an estimate, so such an effect can still run.
	replaced [4]map[ymxs.Register]bool
	// The breaches of rule 5: for each period those of the rows, and then
	// those of each timer.
	breaches [4][5]*breaches
	// For Unheard: what each row does with each period, where this is not
	// nil, and the row at which the rows of the loop come again, or None.
	places [][4]place
	again  int
	// For Unheard too: the pending starts that a later one replaced. Each can
	// have begun before that row, since the end before it is an estimate. One
	// is enough for each target, and one with copy from frame.
	dropped map[ymxs.Timer][]effect
	// For each row its breaches of rules 1(a), 1(f) and 2 in the first pass: a
	// bit for each timer, for each voice on each timer, and for each other
	// timer on each timer.
	broken []uint32
	// How far a row number is ahead of the row of the tune: 0 in the first
	// pass.
	ahead int
}

// silencing is the registers that can silence an input of the mixer: R7 and
// the volumes.
var silencing = []ymxs.Register{ymxs.R7, ymxs.R8, ymxs.R9, ymxs.R10}

// silence is the inputs of the mixer that the value of a register silences,
// as the bits of SPEC.md 2.4. reckoned is set where the value depends on an
// estimate.
type silence struct {
	inputs   int
	reckoned bool
}

// periods is the periods of rule 5: those of the tones of voices A to C, and
// that of the noise. inputs is the inputs of the mixer that have one of these
// periods, and noise is the place of the noise in both.
var periods = [4][]ymxs.Register{{ymxs.R0, ymxs.R1}, {ymxs.R2, ymxs.R3},
	{ymxs.R4, ymxs.R5}, {ymxs.R6}}

var inputs = [4]int{0b000001, 0b000010, 0b000100, 0b111000}

const noise = 3

// breaches is the rows that break rule 5 for one period: the rows that set
// it, or those in which one timer runs on it. register is for the text of the
// warning.
type breaches struct {
	register          ymxs.Register
	first, last, rows int
	reckoned          bool
}

func (w *writing) run() []string {
	w.set = map[ymxs.Register]bool{}
	w.silences = map[ymxs.Register]silence{}
	w.broken = make([]uint32, len(w.tune.Table.Rows))
	for at, row := range w.tune.Table.Rows {
		w.begin(at, row)
		// The operations come first, in the order a frame performs them.
		for _, one := range ymxs.Operations(row) {
			w.kept[one.Timer] = w.kept[one.Timer].After(one.Operation)
			w.operation(at, one.Timer, one.Operation, row)
		}
		w.registers(at, row)
		w.syncs(at, row)
		w.silent(at, row)
		if w.places != nil {
			w.placed(at, row)
		}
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
	w.breached()
	if repeat, repeats := w.tune.Table.Repeat(); repeats && w.places == nil {
		w.loop(repeat)
	}
	return w.said
}

// loop goes through the rows of the loop once more, with what the last row
// leaves on each timer. Rules 1(a), 1(f) and 2 are reported where the first
// pass does not have the breach (SPEC.md 6.3 step 7). The row numbers count on
// after the last row.
func (w *writing) loop(repeat int) {
	rows := w.tune.Table.Rows
	w.ahead = len(rows) - repeat
	for at, row := range rows[repeat:] {
		at += len(rows)
		w.begin(at, row)
		for _, one := range ymxs.Operations(row) {
			w.kept[one.Timer] = w.kept[one.Timer].After(one.Operation)
			w.operation(at, one.Timer, one.Operation, row)
		}
		w.registers(at, row)
		w.syncs(at, row)
		w.restores(row)
	}
	for _, timer := range ymxs.Timers {
		if runs, on := w.running[timer]; on {
			w.collided(timer, runs)
		}
	}
}

// reports reports whether this breach gets a warning, one with the effect of
// runs and a bit of broken. In the loop one that the first pass has too is
// left out, and so is an effect with a warning of rule 1(d).
func (w *writing) reports(at int, runs *running, bit int) bool {
	if w.ahead == 0 {
		w.broken[at] |= 1 << bit
		return true
	}
	return !runs.wrapped && w.broken[at-w.ahead]>>bit&1 == 0
}

// begin begins a pending start where the effect before it has ended. This
// comes before the operations of the row (SPEC.md 6.3 step 1).
func (w *writing) begin(at int, row ymxs.Row) {
	for _, timer := range ymxs.Timers {
		pending, on := w.pending[timer]
		if !on {
			continue
		}
		if _, runs := w.runs(timer, at); runs {
			continue
		}
		delete(w.pending, timer)
		w.starts(at, timer, pending, row, true)
	}
}

// repeats reports whether this is the repeat row. A writer stops every effect
// there, so that the loop starts in the same way each time.
func (w *writing) repeats(at int) bool {
	to, on := w.tune.Table.Repeat()
	return on && (to == at || w.again == at)
}

// shared checks rule 2: two effects write one register, so the order of their
// ticks decides the sound. It is reported for the row where the second one
// starts. In the loop an effect from an earlier row that this row ends is left
// out.
func (w *writing) shared(at int, timer ymxs.Timer, target ymxs.Target, row ymxs.Row,
	begun bool) {
	registers := written(target)
	for _, one := range ymxs.Timers {
		runs, on := w.running[one]
		if one == timer || !on || at >= runs.until {
			continue
		}
		if w.ahead != 0 && runs.from < at && endsEffect(row.Operations[one]) {
			continue
		}
		for _, register := range registers {
			if !has(written(runs.target()), register) {
				continue
			}
			if w.reports(at, runs, 16+4*int(timer)+int(one)) {
				w.say(at, timer, fmt.Sprintf("starts on %s, where Timer %s runs: rule 2"+
					" leaves the order of two timers writing one register to the writer",
					register, one), runs.reckoned() || begun)
			}
			break
		}
	}
}

// endsEffect reports whether the operation ends the effect before it: a stop,
// or a start that is not deferred.
func endsEffect(operation ymxs.Operation) bool {
	switch o := operation.(type) {
	case ymxs.Start:
		return !o.Deferred
	case ymxs.Stop:
		return true
	}
	return false
}

// wrap checks rule 1 at the end of the tune: an effect still runs when the
// tune repeats, so it goes on in the loop, where no row started it.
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
		// copy from frame is allowed, as in rule 1(e)
		if runs.effect.copies() {
			continue
		}
		// rule 1(d): a change here stops the warning only where it sets the
		// rate or resets the timer; with a mapping or a cut alone the effect
		// from the pass before goes on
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
		runs.wrapped = true
		said := fmt.Sprintf("the tune repeats to row %d, and Timer %s runs on %s when its"+
			" last row has played: the wrap resumes with the timer running from the pass"+
			" before", to, timer, written(runs.target())[0])
		if runs.reckoned() {
			said += reckoned
		}
		w.said = append(w.said, said)
	}
}

// collided makes one warning for all rows that wrote a register of this
// effect.
func (w *writing) collided(timer ymxs.Timer, runs *running) {
	if runs.collisions == 0 {
		return
	}
	register := written(runs.target())[0]
	if runs.collisions == 1 {
		w.say(runs.first, timer, fmt.Sprintf("runs on %s, and this row sets it", register),
			runs.reckoned())
	} else {
		from := runs.from
		if from >= len(w.tune.Table.Rows) {
			from -= w.ahead
		}
		said := fmt.Sprintf("rows %d to %d%s: Timer %s runs on %s from row %d, and %d of"+
			" them set it", runs.first-w.ahead, runs.last-w.ahead, w.afterWrap(), timer,
			register, from, runs.collisions)
		if runs.reckoned() {
			said += reckoned
		}
		w.said = append(w.said, said)
	}
	runs.collisions, runs.first = 0, -1
}

// operation follows one operation, in the order of a frame. A change leaves
// the effect and a pending start as they are (SPEC.md 6.3 step 2). A start
// without a valid source or target is skipped, since it has an error already.
func (w *writing) operation(at int, timer ymxs.Timer, operation ymxs.Operation,
	row ymxs.Row) {
	switch o := operation.(type) {
	case ymxs.Start:
		after := w.kept[timer]
		if !ymxs.Selects(w.tune, o.Source) || after.Target == nil {
			return
		}
		started := effect{start: o, kept: after, cut: ymxs.StartCut(w.tune, o)}
		if runs, on := w.runs(timer, at); o.Deferred && on {
			// the running effect now plays to its end once, and then the
			// start begins
			if before, waits := w.pending[timer]; waits && w.places != nil {
				if !slices.ContainsFunc(w.dropped[timer], before.writesAs) {
					w.dropped[timer] = append(w.dropped[timer], before)
				}
				runs.changed = true
				runs.until = math.MaxInt32
			}
			if !runs.changed {
				runs.until = min(runs.until, w.until(at, runs.effect, false))
			}
			w.pending[timer] = started
			return
		}
		delete(w.pending, timer)
		w.starts(at, timer, started, row, false)
	case ymxs.Change:
		// The estimated end is that of the rate and the cut at the start. A
		// warning can rest on it after a change too, but Unheard cannot.
		if runs, on := w.runs(timer, at); on && w.places != nil {
			runs.changed = true
			runs.until = math.MaxInt32
		}
	case ymxs.Stop:
		delete(w.pending, timer)
		w.replaced[timer] = nil
		delete(w.dropped, timer)
		runs, on := w.running[timer]
		delete(w.running, timer)
		// Rule 3: a stop where no source ran on this timer is reported. Two
		// stops are allowed: one of a source that has ended by the estimate
		// (3(b)), and one on the repeat row, where a writer stops every
		// effect so that the loop starts in the same way each time.
		if !on && w.ahead == 0 && !w.repeats(at) {
			w.say(at, timer, "stops an effect this timer has not started", false)
		}
		if on {
			w.collided(timer, runs)
		}
	}
}

// restores stops the effect of each timer the row restores, at the end of the
// frame, and drops a pending start (SPEC.md 4.7).
func (w *writing) restores(row ymxs.Row) {
	for _, timer := range ymxs.Timers {
		if !row.Restores[timer] {
			continue
		}
		delete(w.pending, timer)
		w.replaced[timer] = nil
		delete(w.dropped, timer)
		runs, on := w.running[timer]
		delete(w.running, timer)
		if on {
			w.collided(timer, runs)
		}
	}
}

// starts puts the effect on the timer from this row on, in place of the one
// before. begun is set where the start was pending.
func (w *writing) starts(at int, timer ymxs.Timer, started effect, row ymxs.Row,
	begun bool) {
	if w.ahead == 0 {
		w.frame(at, timer, started, row, begun)
	}
	w.shared(at, timer, started.target(), row, begun)
	delete(w.dropped, timer)
	before, on := w.running[timer]
	if !started.start.Deferred {
		w.replaced[timer] = nil
	} else if on {
		if w.replaced[timer] == nil {
			w.replaced[timer] = map[ymxs.Register]bool{}
		}
		for _, register := range written(before.target()) {
			w.replaced[timer][register] = true
		}
	}
	if on {
		w.collided(timer, before)
	}
	runs := &running{effect: started, from: at,
		until: w.until(at, started, true), begun: begun, first: -1, last: -1}
	// Without timerReset the first tick comes at the end of the period before,
	// so the source can end after the estimate, as with a change.
	if on && !started.start.Change.TimerReset && w.places != nil {
		runs.changed = true
		runs.until = math.MaxInt32
	}
	w.running[timer] = runs
}

// frame checks rule 4: before copy from frame starts on a register, a row
// must have set it, this one or an earlier one. Until then its frame value is
// 0 (SPEC.md 3.8.1). For a deferred start this is the first row after the
// switch (6.2(e)).
func (w *writing) frame(at int, timer ymxs.Timer, started effect, row ymxs.Row,
	begun bool) {
	if !started.copies() {
		return
	}
	for _, register := range written(started.target()) {
		if _, set := row.Registers[register]; set || w.set[register] {
			continue
		}
		w.say(at, timer, fmt.Sprintf("starts copy from frame on %s before a row sets %s:"+
			" its frame value is 0", ymxs.TargetName(started.target()), register), begun)
	}
}

// registers checks rule 1: a row sets a register while an effect runs on it.
// With copy from frame the row is meant to set the register (rule 1(e)).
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
		if !hit || !w.reports(at, runs, int(timer)) {
			continue
		}
		if runs.first < 0 {
			runs.first = at
		}
		runs.last = at
		runs.collisions++
	}
}

// syncs checks rule 1(f): a row syncs a voice while an effect runs on its
// period. The sync is then left to the effect (SPEC.md 3.9.3). This is so for
// any target with the period of the voice, and for copy from frame too.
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
				if !has(period, register) {
					continue
				}
				if w.reports(at, runs, 4+3*int(timer)+int(voice)) {
					w.say(at, timer, fmt.Sprintf("runs on %s, and this row syncs voice %s:"+
						" the frame leaves the sync to the effect", register, voice),
						runs.reckoned())
				}
				break
			}
		}
	}
}

// silent checks rule 5: this row sets the period of a silent tone or of
// silent noise, or an effect runs on it.
//
// The value of R7 to R10 is unknown until a row sets it, from row 0 and again
// from the repeat row, and from an effect on it until the first row after that
// (rule 5(c)).
func (w *writing) silent(at int, row ymxs.Row) {
	exempt := at == 0 || w.repeats(at)
	if exempt {
		clear(w.silences)
	}
	for _, register := range silencing {
		value, sets := row.Registers[register]
		if !sets {
			continue
		}
		// An effect that is still on the register here has run out by the
		// estimate, and one that a deferred start has replaced has ended by it.
		one := silence{inputs: silenced(register, value)}
		for _, runs := range w.running {
			one.reckoned = one.reckoned || has(written(runs.target()), register)
		}
		for _, replaced := range w.replaced {
			one.reckoned = one.reckoned || replaced[register]
		}
		w.silences[register] = one
	}
	for _, runs := range w.running {
		if at < runs.until {
			w.unknown(runs.target())
		}
	}
	for _, pending := range w.pending {
		w.unknown(pending.target())
	}
	for _, dropped := range w.dropped {
		for _, one := range dropped {
			w.unknown(one.target())
		}
	}
	// The last row of a tune that plays once is exempt too.
	if _, repeats := w.tune.Table.Repeat(); exempt ||
		!repeats && at == len(w.tune.Table.Rows)-1 {
		return
	}
	silent, certain := 0, 0
	for _, one := range w.silences {
		silent |= one.inputs
		if !one.reckoned {
			certain |= one.inputs
		}
	}
	for period, of := range inputs {
		if silent&of == of && (period == noise || !row.Syncs[ymxs.Voice(period)]) {
			w.breaks(at, row, period, certain&of != of)
		}
	}
}

// unknown removes the values of the registers that an effect writes.
func (w *writing) unknown(target ymxs.Target) {
	for _, register := range written(target) {
		delete(w.silences, register)
	}
}

// silenced returns the inputs of the mixer that this value silences: the bits
// of R7, or the tone and the noise of a voice whose volume is 0.
func silenced(register ymxs.Register, value int) int {
	switch {
	case register == ymxs.R7:
		return value
	case value == 0:
		return 0b001001 << (ymxs.Number(register) - ymxs.Number(ymxs.R8))
	}
	return 0
}

// breaks counts this row for a silent period where the row sets it, and for
// each timer that runs on it.
func (w *writing) breaks(at int, row ymxs.Row, period int, rests bool) {
	registers := periods[period]
	for _, register := range registers {
		if _, set := row.Registers[register]; set {
			w.breach(at, period, 0, registers[0], rests)
			break
		}
	}
	for _, timer := range ymxs.Timers {
		runs, on := w.runs(timer, at)
		if !on {
			continue
		}
		for _, register := range written(runs.target()) {
			if has(registers, register) {
				w.breach(at, period, 1+int(timer), register, rests || runs.reckoned())
				break
			}
		}
	}
}

func (w *writing) breach(at, period, by int, register ymxs.Register, rests bool) {
	one := w.breaches[period][by]
	if one == nil {
		one = &breaches{register: register, first: at}
		w.breaches[period][by] = one
	}
	one.last = at
	one.rows++
	one.reckoned = one.reckoned || rests
}

// breached reports the breaches of rule 5: for each period one warning for
// all rows that set it, and one for each timer.
func (w *writing) breached() {
	for period, all := range w.breaches {
		for by, one := range all {
			if one == nil {
				continue
			}
			said := fmt.Sprintf("rows %d to %d: ", one.first, one.last)
			if one.rows == 1 {
				said = fmt.Sprintf("row %d: ", one.first)
			}
			if by == 0 {
				said += one.sets(period)
			} else {
				said += one.runs(period, ymxs.Timers[by-1])
			}
			if one.reckoned {
				said += reckoned
			}
			w.said = append(w.said, said)
		}
	}
}

func (b *breaches) sets(period int) string {
	rows := "this row sets"
	if b.rows > 1 {
		rows = fmt.Sprintf("%d of them set", b.rows)
	}
	if period == noise {
		return rows + " the noise period while each voice has volume 0 or its noise off"
	}
	return rows + " the tone period of voice " + ymxs.Voice(period).String() +
		" while it has volume 0 or its tone off"
}

func (b *breaches) runs(period int, timer ymxs.Timer) string {
	said := fmt.Sprintf("Timer %s runs on %s", timer, b.register)
	if b.rows > 1 {
		said += fmt.Sprintf(" in %d of them", b.rows)
	}
	if period == noise {
		return said + " while each voice has volume 0 or its noise off"
	}
	return said + " while voice " + ymxs.Voice(period).String() +
		" has volume 0 or its tone off"
}

func (w *writing) runs(timer ymxs.Timer, at int) (*running, bool) {
	runs, on := w.running[timer]
	if on && at < runs.until {
		return runs, true
	}
	return nil, false
}

// reckoned is the end of a warning that depends on an estimate.
const reckoned = ", which rests on how long a source that plays once runs, reckoned" +
	" from its rate"

// until returns the row on which an effect that starts at row at ends
// (SPEC.md 6.4). An effect without a rate has no end; it is an error already.
// A source that repeats, copy from frame included, has no end where repeating
// is set. Otherwise this is the end of its first pass, for a deferred start
// that waits for it.
func (w *writing) until(at int, of effect, repeating bool) int {
	if repeating && ymxs.RepeatsOf(w.tune, of.start.Source) || of.kept.Prescaler == nil ||
		of.kept.Count == nil {
		return math.MaxInt32
	}
	return at + ymxs.Frames(ymxs.CutSize(of.cut), *of.kept.Prescaler, *of.kept.Count,
		w.tune.Rate)
}

// written returns the registers a target writes, in the order of its values.
func written(target ymxs.Target) []ymxs.Register {
	return ymxs.TargetRegisters(target)
}

// has reports whether the register is in the list.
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
	w.said = append(w.said, fmt.Sprintf("row %d%s: Timer %s %s%s", at-w.ahead, w.afterWrap(),
		timer, what, said))
}

// afterWrap returns what a warning has after its rows in the loop.
func (w *writing) afterWrap() string {
	if w.ahead == 0 {
		return ""
	}
	return ", after the wrap"
}
