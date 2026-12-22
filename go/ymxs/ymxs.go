// Package ymxs defines tune data for the Atari ST's YM2149 and MC68901.
// doc/SPEC.md defines playback and validation.
//
// A frame applies a tune row's register writes and timer operations. A
// tick reads a source row, and its target writes value i of the row
// through the part of register i of the target. Transformation lookups are
// optional: part 0 is the identity, which writes each value as it is.
//
// A tune has a list of sources and a list of transformations. A start
// selects a source by its number, 0 for copy from frame, and a mapping
// selects the transformation of each register by its number, 0 for the
// identity. Start supplies a source, a target and a change: a prescaler, a
// count, a mapping and a cut, each optional, and the two resets. A field
// the start leaves has the value its timer keeps. Change sets the fields
// it has on the running effect without restarting its source, and as the
// values the timer keeps. A deferred start retains the values of its row
// while pending. Volume transformations can scale a sample or fade it
// while playback continues from its current place.
//
// The check package validates the numbers of sources and parts, lookup
// sizes, keys, mapped values and source widths. JSON, CSV and player binary
// layouts are separate encodings of these types.
package ymxs

// Multi is several tunes, which a host plays as a tune with subtunes. A
// multi of one tune is a single tune.
type Multi struct {
	Tunes []Tune
}

// Tune is one tune: its title, its sources and its transformations, which
// a start and a mapping select by number, and its rows, one a frame at the
// tune's rate (SPEC.md 1.3, 1.9). The author made the tune, the composer
// wrote its music, and the comments are lines of text about it, separated
// by line feeds; each is empty where a tune has none.
type Tune struct {
	Title           string
	Author          string
	Composer        string
	Writer          string
	Comments        string
	Rate            int
	Sources         []Source
	Transformations []Transformation
	Table           Table[Row]
}

// Table is rows, and the row they repeat to after the last row, or none
// for a table that plays once. A tune's rows are one of these and so are a
// source's: the tune's advance one a frame, the source's one a tick, and
// that is the whole difference.
//
// The repeat row is read through Repeat, so a table is either repeating or
// playing once alone. A repeat row is any int, -1 included: a check
// reports one outside the rows (SPEC.md 1.11).
type Table[T any] struct {
	Rows    []T
	repeat  int  // the row it repeats to, where repeats is set
	repeats bool // whether the table repeats
}

// None is the repeat row Repeat returns for a table that plays once.
const None = -1

// Repeating is a table that repeats to at.
func Repeating[T any](rows []T, at int) Table[T] {
	return Table[T]{Rows: rows, repeat: at, repeats: true}
}

// Once is a table that plays once.
func Once[T any](rows []T) Table[T] {
	return Table[T]{Rows: rows, repeat: None}
}

// Repeat is the row the table repeats to, and whether it repeats at all.
func (t Table[T]) Repeat() (int, bool) {
	return t.repeat, t.repeats
}

// Row is one row: the registers it sets, its operation on the effect of
// each timer, the voices whose square it syncs before it writes their
// periods (SPEC.md 3.9), the sync lengths it sets, 1 to 16 steps (3.9.1),
// the timers it claims from the host before its frame and the timers it
// restores to the host after it (4.7). A register absent from the first
// map is one the row does not write; a timer absent from the second is one
// the row leaves running; a voice absent from the sync lengths keeps its
// length, 1 before a row sets it (1.6). Syncs is true at the index of each
// voice the row syncs, Claims at the index of each timer it claims and
// Restores at the index of each timer it restores.
type Row struct {
	Registers  map[Register]int
	Operations map[Timer]Operation
	Syncs      [3]bool
	SyncSteps  map[Voice]int
	Claims     [4]bool
	Restores   [4]bool
}

// Operation is one row's operation on the effect of one timer: a Start, a
// Change or a Stop. An effect is a source connected to a target on one timer
// through a mapping, under a cut, at the rate its prescaler and count come
// to (SPEC.md 1.7).
type Operation interface {
	operation()
}

// Start starts source Source of the tune, or copy from frame where it is
// Frame, on the target the timer keeps after the row, with the fields of
// Change. A Target the start has sets the target the timer keeps, and a nil
// Target leaves it; each field the change leaves has the value the timer
// keeps, and a cut it leaves is the whole table of the source (SPEC.md 1.7).
//
// With Deferred set on a running effect, the start remains pending until
// the last row of the cut of the running effect. It keeps the values of its
// row while pending, even if a Change changes the running effect (SPEC.md
// 3.5).
type Start struct {
	Source   int
	Target   Target
	Deferred bool
	Change   Change
}

// Change sets each of the prescaler, the count, the parts of the mapping and
// the cut it has: on the effect the timer runs, and as the values the timer
// keeps for a later start. A nil field is one the change leaves; Mapping
// maps a register to the number of the transformation of its part, 0 the
// identity, and a register absent from it keeps its part. The two resets
// are those of a start (SPEC.md 3.4). A change of the count bends a note; a
// change with the place's reset set and no field restarts the source at the
// same rate.
type Change struct {
	Prescaler  *Prescaler
	Count      *int
	Mapping    map[Register]int
	Cut        *Cut
	TimerReset bool
	PlaceReset bool
}

// Stop stops the effect: its timer stops, and the effect is idle until a
// later row starts a source on it.
type Stop struct{}

// Cut is the rows of its source that an effect reads, First to Last, each
// 0 to R - 1 of a source of R rows. After the last row, the next tick of a
// source that repeats reads its repeat row where the cut includes it, and
// the first row of the cut where it does not; a source that plays once ends
// at the last row (SPEC.md 3.7). Whole is the cut of every row, and the zero
// Cut is the cut of row 0 alone.
type Cut struct {
	First int
	Last  int
}

func (Start) operation()  {}
func (Change) operation() {}
func (Stop) operation()   {}

// Target writes a row of one, two or three mapped source values to YM2149
// registers in target order, value i through the part of register i
// (SPEC.md 3.1.1).
type Target interface {
	target()
}

// SetRegister writes one mapped source value to a YM2149 register:
// setR0 to setR13.
type SetRegister struct {
	Register Register
}

// SetTone is the tone period of one voice, fine then coarse; with Sync set,
// as the writes of a sync of its square (SPEC.md 3.9).
type SetTone struct {
	Voice Voice
	Sync  bool
}

// SetNoise is the noise period and the volume of one voice. R6 is one
// register for the three voices, so two of these running at once write one
// period and the later tick's write remains.
type SetNoise struct {
	Voice Voice
}

// SetEnvelope is the envelope period, fine then coarse.
type SetEnvelope struct{}

// SetVoice writes tone fine, tone coarse and volume for one voice.
// Identity parts preserve pitch while an optional transformation on the
// volume scales volume levels. Volume bit 4 selects the envelope
// generator. With Sync set, the period is the writes of a sync of its
// square, and the volume follows them (SPEC.md 3.9).
type SetVoice struct {
	Voice Voice
	Sync  bool
}

// SetBuzzer is the envelope period and the shape, which every write
// restarts.
type SetBuzzer struct{}

func (SetRegister) target() {}
func (SetTone) target()     {}
func (SetNoise) target()    {}
func (SetEnvelope) target() {}
func (SetVoice) target()    {}
func (SetBuzzer) target()   {}

// Source is a name and a table of rows read one a tick, each a list of one,
// two or three values, every row of one length: the values a row the target
// of an effect that runs it reads. Each value passes through the part of
// its register before the target writes it: unchanged through the identity,
// or as a lookup key through a transformation (SPEC.md 3.2, 3.6).
type Source struct {
	Name  string
	Table Table[[]int]
}

// Transformation is a lookup table: source value k selects Entries[k] as
// the value written. The list has 1 to MostEntries entries, each 0 to
// MostEntry; keys run from 0 to the entry count minus one. A table scales
// sample levels without copying the source, and the parts of a mapping
// select it by number (SPEC.md 3.6).
type Transformation struct {
	Name    string
	Entries []int
}

// Voice is one of the three voices of the YM2149, which a target names
// where it writes the registers of one.
type Voice int

// The three voices, A to C.
const (
	VoiceA Voice = iota
	VoiceB
	VoiceC
)

// Voices is every voice, in the order they are declared.
var Voices = []Voice{VoiceA, VoiceB, VoiceC}

// String is the voice's letter, A to C.
func (v Voice) String() string {
	return string(rune('A' + int(v)))
}

// Register is one of the fourteen YM2149 registers a row sets and a target
// writes. Two of the chip's sixteen are its I/O ports, outside a tune.
type Register int

// The fourteen registers, R0 to R13.
const (
	R0 Register = iota
	R1
	R2
	R3
	R4
	R5
	R6
	R7
	R8
	R9
	R10
	R11
	R12
	R13
)

// Registers is every register, in the order they are declared.
var Registers = []Register{R0, R1, R2, R3, R4, R5, R6, R7, R8, R9, R10, R11, R12, R13}

// String is the register's name, R0 to R13.
func (r Register) String() string {
	return "R" + itoa(int(r))
}

// Timer is one of the MC68901's four timers. A row sets an effect on one,
// and the timer is the effect.
type Timer int

// The four timers.
const (
	TimerA Timer = iota
	TimerB
	TimerC
	TimerD
)

// Timers is every timer, in the order they are declared.
var Timers = []Timer{TimerA, TimerB, TimerC, TimerD}

// String is the timer's letter, A to D.
func (t Timer) String() string {
	return string(rune('A' + int(t)))
}

// Prescaler is a timer's first divisor. Its rate is the clock divided by
// the prescaler times the count.
type Prescaler int

// The seven prescalers the MC68901 has.
const (
	By4 Prescaler = iota
	By10
	By16
	By50
	By64
	By100
	By200
)

// Prescalers is every prescaler, in the order they are declared.
var Prescalers = []Prescaler{By4, By10, By16, By50, By64, By100, By200}

// itoa is strconv.Itoa for a small number, so that this file needs
// the standard library alone.
func itoa(n int) string {
	if n < 10 {
		return string(rune('0' + n))
	}
	return string(rune('0'+n/10)) + string(rune('0'+n%10))
}
