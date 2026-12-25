package ymxs

import (
	"fmt"
	"maps"
	"slices"
	"strings"
)

// Functions that read values from a tune, and that build one. None of them
// changes its argument.

// ------------------------------------------------------------- a table

// Size returns the number of rows.
func Size[T any](table Table[T]) int {
	return len(table.Rows)
}

// NewRow returns a row that only sets registers.
func NewRow(registers map[Register]int) Row {
	return Row{Registers: registers, Operations: map[Timer]Operation{}}
}

// MostRows is the most rows of a tune, 5.8 hours at 50 Hz (SPEC.md 1.4,
// 1.11).
const MostRows = 1 << 20

// MostSteps is the longest sync (SPEC.md 1.6, 1.11).
const MostSteps = 16

// FirstSteps is the sync length of a voice before a row sets it (SPEC.md
// 1.6).
const FirstSteps = 1

// Steps returns the sync length of the voice after the row: the length the
// row sets, or otherwise before, the length before the row (SPEC.md 1.6).
func Steps(row Row, voice Voice, before int) int {
	if steps, ok := row.SyncSteps[voice]; ok {
		return steps
	}
	return before
}

// Operations returns the operations of a row, in the order of the timers.
//
// The row has them in a map, which has no fixed order. A writer reads the row
// through this function, so that it writes the same file every time.
func Operations(row Row) []TimerOperation {
	var out []TimerOperation
	for _, timer := range Timers {
		if operation, ok := row.Operations[timer]; ok {
			out = append(out, TimerOperation{Timer: timer, Operation: operation})
		}
	}
	return out
}

// TimerOperation is a timer and the operation of a row on it.
type TimerOperation struct {
	Timer     Timer
	Operation Operation
}

// RegisterValue is a register with a value, or with the number of a
// transformation.
type RegisterValue struct {
	Register Register
	Value    int
}

// Registered returns the registers a row sets, in register order.
func Registered(row Row) []RegisterValue {
	return Ordered(row.Registers)
}

// Ordered returns the entries of a map from registers, in register order. The
// map is that of a row or of a mapping.
func Ordered(values map[Register]int) []RegisterValue {
	var out []RegisterValue
	for _, register := range Registers {
		if value, ok := values[register]; ok {
			out = append(out, RegisterValue{Register: register, Value: value})
		}
	}
	return out
}

// IsEmpty reports whether the row leaves every register and effect as it is.
func IsEmpty(row Row) bool {
	return len(row.Registers) == 0 && len(row.Operations) == 0
}

// -------------------------------------------------------------- a tune

// Rows returns the rows of the tune.
func Rows(tune Tune) []Row {
	return tune.Table.Rows
}

// Identity is the number of the identity: the transformation that writes each
// value as it is (SPEC.md 3.6.2).
const Identity = 0

// Frame is the source number of copy from frame, whose values are those of
// the frame (SPEC.md 3.8).
const Frame = 0

// Selects reports whether a start can select number: 0 for copy from frame,
// or the number of a source of the tune (SPEC.md 1.9).
func Selects(tune Tune, number int) bool {
	return number >= 0 && number <= len(tune.Sources)
}

// SourceAt returns the source with this number, from 1 on, and true. For 0,
// copy from frame, it returns false (SPEC.md 1.9). It panics where the tune
// has no source of this number.
func SourceAt(tune Tune, number int) (Source, bool) {
	if !Selects(tune, number) {
		panic(fmt.Sprintf("no source %d: the tune has %d", number, len(tune.Sources)))
	}
	if number == Frame {
		return Source{}, false
	}
	return tune.Sources[number-1], true
}

// SizeOf returns the number of rows of a source of the tune. Copy from frame
// has 1 (SPEC.md 3.8.2).
func SizeOf(tune Tune, number int) int {
	if source, ok := SourceAt(tune, number); ok {
		return SourceSize(source)
	}
	return 1
}

// RepeatsOf reports whether a source of the tune repeats. Copy from frame
// does (SPEC.md 3.8.2).
func RepeatsOf(tune Tune, number int) bool {
	if source, ok := SourceAt(tune, number); ok {
		_, repeats := source.Table.Repeat()
		return repeats
	}
	return true
}

// TimersOf returns the timers of the tune (SPEC.md 1.10): every timer that a
// row starts a source on, claims or restores. A program can call the player
// from the 200 Hz clock of the operating system only where the tune leaves
// Timer C alone.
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

// Explicit returns the timers that a row claims or restores (SPEC.md 1.10).
// The host has these before the first frame, and the rows move them between
// the host and the tune (4.7). The player claims the other timers of a tune
// before the first row.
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

// ordered returns the timers in seen, in order.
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

// NewMulti returns a multi of one tune.
func NewMulti(tune Tune) Multi {
	return Multi{Tunes: []Tune{tune}}
}

// TuneAt returns the tune with this number, from 1 on, or an error where the
// multi has no such tune.
func TuneAt(multi Multi, number int) (Tune, error) {
	if number < 1 || number > len(multi.Tunes) {
		return Tune{}, fmt.Errorf("no tune %d: the multi has %d", number, len(multi.Tunes))
	}
	return multi.Tunes[number-1], nil
}

// ------------------------------------------------------------ a target

// Setting returns the target that writes the register.
func Setting(register Register) Target {
	return SetRegister{Register: register}
}

// TargetRegisters returns the registers of a target, in the order in which
// its values are written.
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

// LastTarget is the highest target number of this version. The numbers up to
// 127 are free for later versions (SPEC.md 3.1.2).
const LastTarget = 30

// TargetAt returns the target with this number, or an error where this
// version has no such target.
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

// TargetNumber returns the number of a target, 0 to LastTarget.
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

// TargetName returns the name of a target, as in setR0, setToneA or, for a
// target with Sync set, syncToneA.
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

// TargetColumns returns the number of values in a source row for this target.
func TargetColumns(target Target) int {
	return len(TargetRegisters(target))
}

// TargetMosts returns the largest value each register of the target accepts,
// in order. A source can have larger values where a transformation maps them.
func TargetMosts(target Target) []int {
	var out []int
	for _, register := range TargetRegisters(target) {
		out = append(out, Most(register))
	}
	return out
}

// TargetEqual reports whether two targets are the same.
func TargetEqual(a, b Target) bool {
	if a == nil || b == nil {
		return a == b
	}
	return a == b
}

// ------------------------------------------------------------ a source

// Reported returns a name as it is written in a message (SPEC.md 1.12, csv.md
// 5.4). A line feed in it becomes the two characters \n and a carriage return
// \r, so that the message stays on one line.
func Reported(name string) string {
	return breaks.Replace(name)
}

var breaks = strings.NewReplacer("\n", `\n`, "\r", `\r`)

// SourceColumns returns the number of values in a row of the source. A source
// without rows counts as 1, since a file then has one empty column for it.
func SourceColumns(source Source) int {
	if len(source.Table.Rows) == 0 {
		return 1
	}
	return len(source.Table.Rows[0])
}

// SourceSize returns the number of rows of the source.
func SourceSize(source Source) int {
	return Size(source.Table)
}

// Whole returns the cut with every row of the source (SPEC.md 3.7.1). Files
// up to version 7 have no cuts, and each of their starts reads as this one.
func Whole(source Source) Cut {
	return Cut{First: 0, Last: SourceSize(source) - 1}
}

// CutSize returns the number of rows of a cut. It is the length of a source
// that plays once (SPEC.md 6.4).
func CutSize(cut Cut) int {
	return cut.Last - cut.First + 1
}

// single returns rows with one value each.
func single(values []int) [][]int {
	rows := make([][]int, len(values))
	for at, value := range values {
		rows[at] = []int{value}
	}
	return rows
}

// RepeatingSource returns a source with one value a row that repeats to that
// row.
func RepeatingSource(name string, values []int, repeat int) Source {
	return Source{Name: name, Table: Repeating(single(values), repeat)}
}

// OnceSource returns a source with one value a row that plays once.
func OnceSource(name string, values []int) Source {
	return Source{Name: name, Table: Once(single(values))}
}

// SourceEqual reports whether two sources have the same name, rows and repeat
// row. The readers use it for files up to version 12, where equal sources are
// one source (SPEC.md 1.9 of version 12).
func SourceEqual(a, b Source) bool {
	equal, _ := sourceEqual(a, b)
	return equal
}

// sourceEqual is SourceEqual, and also returns the number of rows it
// compared. Two tables on the same array are equal without a comparison, so a
// source that many rows start costs no time for each of them.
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

// CutOf returns the cut of a start or a change, or false where it has none. A
// start without a cut plays the whole source (see StartCut), and a change
// without one leaves the cut as it is.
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

// StartCut returns the cut a start plays: the one it has, or every row of its
// source where it has none. For copy from frame that is row 0 (SPEC.md 1.7,
// 3.7.1). It panics where the start has no cut and the tune has no source of
// its number.
func StartCut(tune Tune, start Start) Cut {
	if start.Change.Cut != nil {
		return *start.Change.Cut
	}
	return Cut{First: 0, Last: SizeOf(tune, start.Source) - 1}
}

// MappingOf returns the mapping of a start or a change, in register order.
// For a stop it is empty.
func MappingOf(effect Operation) []RegisterValue {
	switch e := effect.(type) {
	case Start:
		return Ordered(e.Change.Mapping)
	case Change:
		return Ordered(e.Mapping)
	}
	return nil
}

// Kept is the values that a timer keeps between operations: a target, a
// prescaler, a count and the part for each register (SPEC.md 1.7). A nil
// field has no value yet, and a register that is not in Parts has the
// identity.
//
// A start or a change sets the ones it has in its frame, also where the start
// is deferred or the timer is idle. A stop and the repeat of the tune leave
// them as they are.
type Kept struct {
	Target    Target
	Prescaler *Prescaler
	Count     *int
	Parts     map[Register]int
}

// KeptNone is the values of a timer before the first frame: the identity for
// every register, and the rest nil.
var KeptNone = Kept{}

// Part returns the number of the transformation for the register.
func (k Kept) Part(register Register) int {
	if part, ok := k.Parts[register]; ok {
		return part
	}
	return Identity
}

// PartsOf returns the numbers of the transformations for the registers of the
// target, in order.
func (k Kept) PartsOf(target Target) []int {
	registers := TargetRegisters(target)
	out := make([]int, len(registers))
	for at, register := range registers {
		out[at] = k.Part(register)
	}
	return out
}

// After returns the values after the operation.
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

// KeptAfter returns the values of every timer after each row, on the first
// pass through the rows (SPEC.md 1.7). A timer that is not in an entry has
// KeptNone.
func KeptAfter(rows []Row) []map[Timer]Kept {
	return KeptFrom(nil, rows)
}

// KeptFrom is KeptAfter for timers that have the values of before when the
// first of these rows is read, such as the repeat row after the last row.
func KeptFrom(before map[Timer]Kept, rows []Row) []map[Timer]Kept {
	out := make([]map[Timer]Kept, len(rows))
	now := map[Timer]Kept{}
	maps.Copy(now, before)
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

// Starting returns a start with every field set.
func Starting(source int, target Target, prescaler Prescaler, count int, timerReset,
	placeReset, deferred bool, mapping map[Register]int, cut Cut) Start {
	return Start{Source: source, Target: target, Deferred: deferred, Change: Change{
		Prescaler: &prescaler, Count: &count, Mapping: mapping, Cut: &cut,
		TimerReset: timerReset, PlaceReset: placeReset}}
}

// Retune returns a change of the rate: the retune of files up to version 12.
func Retune(prescaler Prescaler, count int, timerReset, placeReset bool) Change {
	return Change{Prescaler: &prescaler, Count: &count, TimerReset: timerReset,
		PlaceReset: placeReset}
}

// Remap returns a change of the mapping: the remap of files up to version 12.
func Remap(mapping map[Register]int) Change {
	return Change{Mapping: mapping}
}

// Recut returns a change of the cut: the recut of files up to version 12.
func Recut(cut Cut) Change {
	return Change{Cut: &cut}
}

// Bend returns a change of the count, without a reset, to bend a note.
func Bend(prescaler Prescaler, count int) Change {
	return Retune(prescaler, count, false, false)
}

// Lean returns the same tune with fewer fields. An operation leaves out a
// target, prescaler, count or part that its timer keeps already, and a start
// leaves out a cut of the whole source (SPEC.md 1.7, 3.7.1). A change with no
// field and no reset left is dropped.
//
// From the repeat row on, the value must be the same both on the first pass
// and in the loop, where the timer has the values of the last row. A change
// on the repeat row always has its prescaler and count, since rule 1(d) reads
// them there.
//
// From a deferred start up to the next start that is not deferred, or the next
// stop, a change stays as it is, because the running effect can have other
// values than the timer keeps (SPEC.md 3.5.5).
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
	// the timers with a deferred start before the row, on the first pass and in
	// the loop
	waits, waitsAgain := map[Timer]bool{}, map[Timer]bool{}
	for _, row := range rows {
		for _, one := range Operations(row) {
			wait(waitsAgain, one.Timer, one.Operation)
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
			other := waits[one.Timer] || n >= loop && waitsAgain[one.Timer]
			if change, ok := one.Operation.(Change); ok && other {
				operations[one.Timer] = change
			} else if lean, ok := leanOperation(tune, one.Operation, once, twice,
				n == loop); ok {
				operations[one.Timer] = lean
			}
			wait(waits, one.Timer, one.Operation)
			if n >= loop {
				again[one.Timer] = twice.After(one.Operation)
				wait(waitsAgain, one.Timer, one.Operation)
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

// wait sets the timer in waits at a deferred start, and clears it at another
// start or a stop.
func wait(waits map[Timer]bool, timer Timer, operation Operation) {
	switch o := operation.(type) {
	case Start:
		waits[timer] = o.Deferred
	case Stop:
		waits[timer] = false
	}
}

// leanOperation returns the operation without the fields that the timer keeps
// in both passes. once has the values before the row on the first pass, and
// twice in the loop. The result is false for a change without any field or
// reset left.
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

// leanChange returns the change without the fields that the timer keeps in
// both passes. On the repeat row the prescaler and count stay.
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

// TransformationEqual reports whether two transformations have the same name
// and the same entries. With different names they are separate
// transformations (SPEC.md 3.6.2).
func TransformationEqual(a, b Transformation) bool {
	return a.Name == b.Name && slices.Equal(a.Entries, b.Entries)
}

// LastKey returns the largest source value the transformation can map, and
// whether its number of entries is allowed, 1 to MostEntries. With false the
// check skips the errors that would follow from it (SPEC.md 1.12).
func LastKey(transformation Transformation) (int, bool) {
	entries := len(transformation.Entries)
	return entries - 1, entries >= 1 && entries <= MostEntries
}

// MostEntries is the most entries of a transformation. A source value is a
// byte.
const MostEntries = 256

// MostEntry is the largest value a transformation can write.
const MostEntry = 255
