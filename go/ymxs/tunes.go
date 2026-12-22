package ymxs

import (
	"fmt"
	"slices"
	"strings"
)

// What is read off a structure, read rather than stored. Every function
// here is pure: it reads a structure and returns a value, leaving its
// argument unchanged.

// ------------------------------------------------------------- a table

// Size is how many rows the table has.
func Size[T any](table Table[T]) int {
	return len(table.Rows)
}

// NewRow is a row that sets these registers and leaves every effect alone.
func NewRow(registers map[Register]int) Row {
	return Row{Registers: registers, Operations: map[Timer]Operation{}}
}

// MostRows is the most rows of a tune, 5.8 hours at 50 Hz (SPEC.md 1.4,
// 1.11).
const MostRows = 1 << 20

// MostSteps is the most steps of a sync length, which is 1 to this (SPEC.md
// 1.6, 1.11).
const MostSteps = 16

// FirstSteps is the sync length a voice keeps before the first row that sets
// it (SPEC.md 1.6).
const FirstSteps = 1

// Steps is the sync length voice keeps after row, before the length it keeps
// before the row: the length the row sets, and before where the row leaves
// it (SPEC.md 1.6).
func Steps(row Row, voice Voice, before int) int {
	if steps, ok := row.SyncSteps[voice]; ok {
		return steps
	}
	return before
}

// Operations is the operations this row performs, in the order the
// timers are declared, as pairs.
//
// A row is built on a plain map, whose iteration order belongs to the
// caller rather than the row. A form that writes one row twice must write
// it identically both times, and reads the row through this.
func Operations(row Row) []TimerOperation {
	var out []TimerOperation
	for _, timer := range Timers {
		if operation, ok := row.Operations[timer]; ok {
			out = append(out, TimerOperation{Timer: timer, Operation: operation})
		}
	}
	return out
}

// TimerOperation is one timer and the operation a row performs on it.
type TimerOperation struct {
	Timer     Timer
	Operation Operation
}

// RegisterValue is one register and a value: the value a row sets it to,
// or the number of the part of a mapping.
type RegisterValue struct {
	Register Register
	Value    int
}

// Registered is the registers this row sets, in the order they are
// declared, as pairs.
func Registered(row Row) []RegisterValue {
	return Ordered(row.Registers)
}

// Ordered is the entries of a map keyed by register, in register order, as
// pairs: the registers of a row, or the parts of a mapping.
func Ordered(values map[Register]int) []RegisterValue {
	var out []RegisterValue
	for _, register := range Registers {
		if value, ok := values[register]; ok {
			out = append(out, RegisterValue{Register: register, Value: value})
		}
	}
	return out
}

// IsEmpty is whether the row sets no register and leaves every effect
// alone.
func IsEmpty(row Row) bool {
	return len(row.Registers) == 0 && len(row.Operations) == 0
}

// -------------------------------------------------------------- a tune

// Rows is the rows of the tune, one a frame.
func Rows(tune Tune) []Row {
	return tune.Table.Rows
}

// Identity is the number of the identity, the part that writes each value
// as it is (SPEC.md 3.6.2).
const Identity = 0

// Frame is the number of copy from frame, the source of a start whose row is
// the frame values (SPEC.md 3.8).
const Frame = 0

// Selects is whether number is the number of a source of the tune or of
// copy from frame: 0 to the sources of the tune (SPEC.md 1.9).
func Selects(tune Tune, number int) bool {
	return number >= 0 && number <= len(tune.Sources)
}

// SourceAt is source number of the tune, 1 upward, with true, and the zero
// Source with false for copy from frame, source 0 (SPEC.md 1.9). It panics
// where the number is outside 0 to the sources of the tune.
func SourceAt(tune Tune, number int) (Source, bool) {
	if !Selects(tune, number) {
		panic(fmt.Sprintf("no source %d: the tune has %d", number, len(tune.Sources)))
	}
	if number == Frame {
		return Source{}, false
	}
	return tune.Sources[number-1], true
}

// SizeOf is the rows of source number of the tune: 1 for copy from frame, a
// source of one row (SPEC.md 3.8.2).
func SizeOf(tune Tune, number int) int {
	if source, ok := SourceAt(tune, number); ok {
		return SourceSize(source)
	}
	return 1
}

// RepeatsOf is whether source number of the tune repeats: copy from frame
// repeats to row 0 (SPEC.md 3.8.2).
func RepeatsOf(tune Tune, number int) bool {
	if source, ok := SourceAt(tune, number); ok {
		_, repeats := source.Table.Repeat()
		return repeats
	}
	return true
}

// TimersOf is the timers of the tune (SPEC.md 1.10): every timer a row
// starts a source on, claims or restores. A player claims the implicit ones
// before the first row, and a tune that leaves Timer C alone can be hosted
// from the operating system's 200 Hz clock.
func TimersOf(tune Tune) []Timer {
	seen := explicit(tune)
	for _, row := range Rows(tune) {
		for _, one := range Operations(row) {
			if _, ok := one.Operation.(Start); ok {
				seen[one.Timer] = true
			}
		}
	}
	return ordered(seen)
}

// Explicit is the explicit timers of the tune: every timer a row claims or
// restores (SPEC.md 1.10). The host has each before the first frame, and
// the claims and the restores of the rows move it between the host and the
// tune (4.7).
func Explicit(tune Tune) []Timer {
	return ordered(explicit(tune))
}

func explicit(tune Tune) map[Timer]bool {
	seen := map[Timer]bool{}
	for _, row := range Rows(tune) {
		for _, timer := range Timers {
			if row.Claims[timer] || row.Restores[timer] {
				seen[timer] = true
			}
		}
	}
	return seen
}

// ordered is the timers of seen in the order they are declared.
func ordered(seen map[Timer]bool) []Timer {
	var out []Timer
	for _, timer := range Timers {
		if seen[timer] {
			out = append(out, timer)
		}
	}
	return out
}

// ------------------------------------------------------------- a multi

// NewMulti is a multi of one tune.
func NewMulti(tune Tune) Multi {
	return Multi{Tunes: []Tune{tune}}
}

// TuneAt is tune number, 1 upward, the number a host selects. It returns
// an error where the number is outside 1 to the count of the multi's
// tunes.
func TuneAt(multi Multi, number int) (Tune, error) {
	if number < 1 || number > len(multi.Tunes) {
		return Tune{}, fmt.Errorf("no tune %d: the multi has %d", number, len(multi.Tunes))
	}
	return multi.Tunes[number-1], nil
}

// ------------------------------------------------------------ a target

// Setting is the target that writes the register.
func Setting(register Register) Target {
	return SetRegister{Register: register}
}

// TargetRegisters returns the registers this target writes, in
// mapped-value order. The list length is the target width.
func TargetRegisters(target Target) []Register {
	switch t := target.(type) {
	case SetRegister:
		return []Register{t.Register}
	case SetTone:
		return []Register{Fine(t.Voice), Coarse(t.Voice)}
	case SetNoise:
		return []Register{R6, Volume(t.Voice)}
	case SetEnvelope:
		return []Register{R11, R12}
	case SetVoice:
		return []Register{Fine(t.Voice), Coarse(t.Voice), Volume(t.Voice)}
	case SetBuzzer:
		return []Register{R11, R12, R13}
	}
	panic(fmt.Sprintf("no target %T", target))
}

// LastTarget is the number of the last target this version defines; a later
// version numbers further targets up to 127 (SPEC.md 3.1.2).
const LastTarget = 30

// TargetAt is the target numbered, and an error for a number outside 0 to
// LastTarget.
func TargetAt(number int) (Target, error) {
	if number >= 0 && number <= 13 {
		register, err := RegisterAt(number)
		if err != nil {
			return nil, err
		}
		return SetRegister{Register: register}, nil
	}
	switch number {
	case 14, 15, 16:
		return SetTone{Voice: Voice(number - 14)}, nil
	case 17, 18, 19:
		return SetVoice{Voice: Voice(number - 17)}, nil
	case 20:
		return SetEnvelope{}, nil
	case 21:
		return SetBuzzer{}, nil
	case 22, 23, 24:
		return SetNoise{Voice: Voice(number - 22)}, nil
	case 25, 26, 27:
		return SetTone{Voice: Voice(number - 25), Sync: true}, nil
	case 28, 29, 30:
		return SetVoice{Voice: Voice(number - 28), Sync: true}, nil
	}
	return nil, fmt.Errorf("no target %d: a tune reaches 0 to %d", number, LastTarget)
}

// TargetNumber is the number of this target, within the 0 to 127 the
// format reserves.
func TargetNumber(target Target) int {
	switch t := target.(type) {
	case SetRegister:
		return Number(t.Register)
	case SetTone:
		if t.Sync {
			return 25 + int(t.Voice)
		}
		return 14 + int(t.Voice)
	case SetVoice:
		if t.Sync {
			return 28 + int(t.Voice)
		}
		return 17 + int(t.Voice)
	case SetEnvelope:
		return 20
	case SetBuzzer:
		return 21
	case SetNoise:
		return 22 + int(t.Voice)
	}
	panic(fmt.Sprintf("no target %T", target))
}

// TargetName is the name of this target: setR0 to setR13, setToneA to
// setNoiseC for the targets of several registers, and syncToneA to
// syncVoiceC for a tone target and a voice target with Sync set.
func TargetName(target Target) string {
	switch t := target.(type) {
	case SetRegister:
		return "set" + t.Register.String()
	case SetTone:
		if t.Sync {
			return "syncTone" + t.Voice.String()
		}
		return "setTone" + t.Voice.String()
	case SetVoice:
		if t.Sync {
			return "syncVoice" + t.Voice.String()
		}
		return "setVoice" + t.Voice.String()
	case SetEnvelope:
		return "setEnvelope"
	case SetBuzzer:
		return "setBuzzer"
	case SetNoise:
		return "setNoise" + t.Voice.String()
	}
	panic(fmt.Sprintf("no target %T", target))
}

// TargetColumns is the values one row of a source has for this target.
func TargetColumns(target Target) int {
	return len(TargetRegisters(target))
}

// TargetMosts returns the maximum mapped value for each target
// register, in register order. Source lookup keys may be larger.
func TargetMosts(target Target) []int {
	var out []int
	for _, register := range TargetRegisters(target) {
		out = append(out, Most(register))
	}
	return out
}

// TargetEqual is whether two targets are the same target.
func TargetEqual(a, b Target) bool {
	if a == nil || b == nil {
		return a == b
	}
	return a == b
}

// ------------------------------------------------------------ a source

// Reported is a name of a source or of a transformation in a reported line
// (SPEC.md 1.12), or the text in the line of the CSV emitter (csv.md 5.4):
// the text with each line feed written as the two characters \n and each
// carriage return as \r, so the line is one line. The check, the readers
// of both forms and the CSV emitter write every such text through it.
func Reported(name string) string {
	return breaks.Replace(name)
}

// breaks writes a line feed as \n and a carriage return as \r.
var breaks = strings.NewReplacer("\n", `\n`, "\r", `\r`)

// SourceColumns is the values a row of the source: those of row 0, and 1
// for a source of no rows, which a form writes as a source of one value a
// row.
func SourceColumns(source Source) int {
	if len(source.Table.Rows) == 0 {
		return 1
	}
	return len(source.Table.Rows[0])
}

// SourceSize is how many rows the source has.
func SourceSize(source Source) int {
	return Size(source.Table)
}

// Whole is the cut of the whole table of the source, rows 0 to R - 1 of
// its R rows (SPEC.md 3.7.1). A reader of a file of version 7 or before
// reads every start with this cut.
func Whole(source Source) Cut {
	return Cut{First: 0, Last: SourceSize(source) - 1}
}

// CutSize is the rows a cut reads, its last row less its first plus 1,
// which the reckoning of a source that plays once reads (SPEC.md 6.4).
func CutSize(cut Cut) int {
	return cut.Last - cut.First + 1
}

// single is the rows of one value each, one a value of values.
func single(values []int) [][]int {
	rows := make([][]int, len(values))
	for at, value := range values {
		rows[at] = []int{value}
	}
	return rows
}

// RepeatingSource is a source of one value a row that repeats to that row.
func RepeatingSource(name string, values []int, repeat int) Source {
	return Source{Name: name, Table: Repeating(single(values), repeat)}
}

// OnceSource is a source of one value a row that plays once and stops its
// timer.
func OnceSource(name string, values []int) Source {
	return Source{Name: name, Table: Once(single(values))}
}

// SourceEqual is whether two sources are the same source: the same name
// over the same rows, repeating at the same row. A reader of a file of
// version 12 or before lists two equal sources as one (SPEC.md 1.9 of
// version 12).
func SourceEqual(a, b Source) bool {
	equal, _ := sourceEqual(a, b)
	return equal
}

// sourceEqual is SourceEqual, and the count of the rows it reads. Two
// tables of one length and repeat whose rows begin at one element of one
// array are equal without a read of the rows, so a source started at many
// rows compares in constant time.
func sourceEqual(a, b Source) (bool, int) {
	if a.Name != b.Name || len(a.Table.Rows) != len(b.Table.Rows) ||
		a.Table.repeat != b.Table.repeat || a.Table.repeats != b.Table.repeats {
		return false, 0
	}
	if len(a.Table.Rows) == 0 || &a.Table.Rows[0] == &b.Table.Rows[0] {
		return true, 0
	}
	for at, row := range a.Table.Rows {
		if !slices.Equal(b.Table.Rows[at], row) {
			return false, at + 1
		}
	}
	return true, len(a.Table.Rows)
}

// ----------------------------------------------------------- an effect

// CutOf returns the cut a start or a change has, with true. A stop returns
// the zero Cut with false, and so does a start without one, which reads the
// whole table of its source (StartCut), and a change without one, which
// leaves the cut of the running effect.
func CutOf(effect Operation) (Cut, bool) {
	var cut *Cut
	switch e := effect.(type) {
	case Start:
		cut = e.Change.Cut
	case Change:
		cut = e.Cut
	}
	if cut == nil {
		return Cut{}, false
	}
	return *cut, true
}

// StartCut is the cut of a start of the tune: the cut it has, or the whole
// table of its source where it has none, rows 0 to 0 for copy from frame
// (SPEC.md 1.7, 3.7.1). It panics where the start has no cut and its source
// is outside the sources of the tune.
func StartCut(tune Tune, start Start) Cut {
	if start.Change.Cut != nil {
		return *start.Change.Cut
	}
	return Cut{First: 0, Last: SizeOf(tune, start.Source) - 1}
}

// MappingOf is the parts the mapping of an operation lists, in register
// order: the parts of a start or a change, and none for a stop.
func MappingOf(effect Operation) []RegisterValue {
	switch e := effect.(type) {
	case Start:
		return Ordered(e.Change.Mapping)
	case Change:
		return Ordered(e.Mapping)
	}
	return nil
}

// Kept is the values a timer keeps: a target, a prescaler, a count and a
// part a register (SPEC.md 1.7), a nil target, prescaler or count where the
// timer keeps none, and the identity for a register absent from Parts.
// Before the first frame a timer keeps KeptNone. At its frame each start
// sets the target it has, and each start and each change set the
// prescaler, the count and each part they have, deferred or not, on a
// running timer or an idle one; a stop and the wrap leave them as they are.
type Kept struct {
	Target    Target
	Prescaler *Prescaler
	Count     *int
	Parts     map[Register]int
}

// KeptNone is the values of a timer before the first frame: no target, no
// prescaler, no count, and the identity for every register.
var KeptNone = Kept{}

// Part is the part this timer keeps for the register.
func (k Kept) Part(register Register) int {
	if part, ok := k.Parts[register]; ok {
		return part
	}
	return Identity
}

// PartsOf is the parts this timer keeps for the registers of the target, in
// the order of the target.
func (k Kept) PartsOf(target Target) []int {
	registers := TargetRegisters(target)
	out := make([]int, len(registers))
	for at, register := range registers {
		out[at] = k.Part(register)
	}
	return out
}

// After is the values the timer keeps after the operation on it.
func (k Kept) After(operation Operation) Kept {
	var change Change
	switch o := operation.(type) {
	case Start:
		if o.Target != nil {
			k.Target = o.Target
		}
		change = o.Change
	case Change:
		change = o
	default:
		return k
	}
	if change.Prescaler != nil {
		k.Prescaler = change.Prescaler
	}
	if change.Count != nil {
		k.Count = change.Count
	}
	if len(change.Mapping) != 0 {
		parts := make(map[Register]int, len(k.Parts)+len(change.Mapping))
		for register, part := range k.Parts {
			parts[register] = part
		}
		for register, part := range change.Mapping {
			parts[register] = part
		}
		k.Parts = parts
	}
	return k
}

// KeptAfter is the values each timer keeps after each row of the rows, in
// row order from row 0, the first pass: entry N has the values of every
// timer after the operations of row N (SPEC.md 1.7). A timer absent from an
// entry keeps KeptNone.
func KeptAfter(rows []Row) []map[Timer]Kept {
	out := make([]map[Timer]Kept, len(rows))
	now := map[Timer]Kept{}
	for at, row := range rows {
		for _, one := range Operations(row) {
			now[one.Timer] = now[one.Timer].After(one.Operation)
		}
		out[at] = make(map[Timer]Kept, len(now))
		for timer, kept := range now {
			out[at][timer] = kept
		}
	}
	return out
}

// Starting is the start of source source of the tune on the target,
// through the mapping under the cut, setting every field.
func Starting(source int, target Target, prescaler Prescaler, count int, timerReset,
	placeReset, deferred bool, mapping map[Register]int, cut Cut) Start {
	return Start{Source: source, Target: target, Deferred: deferred, Change: Change{
		Prescaler: &prescaler, Count: &count, Mapping: mapping, Cut: &cut,
		TimerReset: timerReset, PlaceReset: placeReset}}
}

// Retune is a change of the prescaler and the count with its two resets, as
// a retune of a file of version 12 reads.
func Retune(prescaler Prescaler, count int, timerReset, placeReset bool) Change {
	return Change{Prescaler: &prescaler, Count: &count, TimerReset: timerReset,
		PlaceReset: placeReset}
}

// Remap is a change of the parts of the mapping, both resets clear.
func Remap(mapping map[Register]int) Change {
	return Change{Mapping: mapping}
}

// Recut is a change of the cut, both resets clear, as a recut of a file of
// version 12 reads.
func Recut(cut Cut) Change {
	return Change{Cut: &cut}
}

// Bend is a bend: the count changes and both resets stay clear.
func Bend(prescaler Prescaler, count int) Change {
	return Retune(prescaler, count, false, false)
}

// Lean is the tune with each field of an operation that a timer keeps
// already left out (SPEC.md 1.7): a target, a prescaler, a count or a part
// of a start or a change equal to the value the timer keeps before the row,
// in the first pass and, at the row the tune repeats to and after it, in
// the loop, which enters the repeat row with the values the last row
// leaves; and the cut of a start that is the whole table of its source
// (3.7.1). A change left with no field and no reset is left out, and the
// row leaves that timer as it is. The prescaler and the count of a change
// at the repeat row stay, so a running effect meets the operation rule 1(d)
// reads. The values every timer keeps after each row are those of the
// tune: a field left out equals the value kept.
func Lean(tune Tune) Tune {
	rows := tune.Table.Rows
	repeat, repeats := tune.Table.Repeat()
	loop := len(rows)
	if repeats && repeat < len(rows) {
		loop = repeat
	}
	first := KeptAfter(rows)
	again := map[Timer]Kept{}
	if len(rows) > 0 {
		for timer, kept := range first[len(rows)-1] {
			again[timer] = kept
		}
	}
	out := make([]Row, len(rows))
	for n, row := range rows {
		before := map[Timer]Kept{}
		if n > 0 {
			before = first[n-1]
		}
		var operations map[Timer]Operation
		if row.Operations != nil {
			operations = make(map[Timer]Operation, len(row.Operations))
		}
		for _, one := range Operations(row) {
			once := before[one.Timer]
			twice := once
			if n >= loop {
				twice = again[one.Timer]
			}
			if lean, ok := leanOperation(tune, one.Operation, once, twice, n == loop); ok {
				operations[one.Timer] = lean
			}
			if n >= loop {
				again[one.Timer] = twice.After(one.Operation)
			}
		}
		out[n] = Row{Registers: row.Registers, Operations: operations, Syncs: row.Syncs,
			SyncSteps: row.SyncSteps, Claims: row.Claims, Restores: row.Restores}
	}
	if repeats {
		tune.Table = Repeating(out, repeat)
	} else {
		tune.Table = Once(out)
	}
	return tune
}

// leanOperation is the operation with the fields once and twice, the
// values of the timer before the row in each pass, both keep left out, and
// false for a change left with no field and no reset.
func leanOperation(tune Tune, operation Operation, once, twice Kept,
	atRepeat bool) (Operation, bool) {
	switch o := operation.(type) {
	case Start:
		if o.Target != nil && o.Target == once.Target && o.Target == twice.Target {
			o.Target = nil
		}
		o.Change = leanChange(o.Change, once, twice, false)
		if cut := o.Change.Cut; cut != nil && Selects(tune, o.Source) &&
			*cut == (Cut{First: 0, Last: SizeOf(tune, o.Source) - 1}) {
			o.Change.Cut = nil
		}
		return o, true
	case Change:
		change := leanChange(o, once, twice, atRepeat)
		if change.Prescaler == nil && change.Count == nil && len(change.Mapping) == 0 &&
			change.Cut == nil && !change.TimerReset && !change.PlaceReset {
			return nil, false
		}
		return change, true
	}
	return operation, true
}

// leanChange is the change with its prescaler, its count and each part that
// both once and twice keep left out; at the repeat row its prescaler and
// its count stay.
func leanChange(change Change, once, twice Kept, atRepeat bool) Change {
	if !atRepeat && change.Prescaler != nil && once.Prescaler != nil &&
		twice.Prescaler != nil && *change.Prescaler == *once.Prescaler &&
		*change.Prescaler == *twice.Prescaler {
		change.Prescaler = nil
	}
	if !atRepeat && change.Count != nil && once.Count != nil && twice.Count != nil &&
		*change.Count == *once.Count && *change.Count == *twice.Count {
		change.Count = nil
	}
	if len(change.Mapping) != 0 {
		mapping := map[Register]int{}
		for register, part := range change.Mapping {
			if once.Part(register) != part || twice.Part(register) != part {
				mapping[register] = part
			}
		}
		change.Mapping = mapping
	}
	return change
}

// ---------------------------------------------------------- a mapping

// TransformationEqual compares names and entries, including entry count
// and order. Equal entries under different names are separate
// transformations (SPEC.md 3.6.2).
func TransformationEqual(a, b Transformation) bool {
	return a.Name == b.Name && slices.Equal(a.Entries, b.Entries)
}

// LastKey returns the entry count minus one, and whether that count is
// within 1 to MostEntries. A false result prevents dependent key checks
// after the entry-count error (SPEC.md 1.12).
func LastKey(transformation Transformation) (int, bool) {
	entries := len(transformation.Entries)
	return entries - 1, entries >= 1 && entries <= MostEntries
}

// MostEntries is the most entries of a transformation: a key is a byte, 0 to
// MostEntry.
const MostEntries = 256

// MostEntry is the largest entry of a transformation, and the largest last
// key.
const MostEntry = 255
